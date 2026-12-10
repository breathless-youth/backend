package project.study.room.support;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import project.study.group.support.GroupProbe;
import project.study.room.dto.RoomMember;
import project.study.room.repository.RoomRepository;
import project.study.room.repository.TaskLeaseRepository;
import project.study.room.service.AutoLeave;
import project.study.room.service.RoomCleanupService;
import project.study.room.service.RoomService;
import project.study.room.service.RoomService.GroupRoomJoin;
import project.study.room.service.RoomStateService;

/**
 * 룸 서비스 통합 테스트 공통 — 실제 유저·그룹 공부방을 만들고 옛 인메모리 테스트와 같은 어휘(join/confirm/cleanupAfter)를 제공한다. 새 방은
 * 그룹 공부방으로만 열리므로 방마다 그룹을 하나 두고, 들어오는 사람을 그 그룹 멤버로 넣은 뒤 앉힌다.
 */
public abstract class RoomTestBase {

    protected static final String TASK = "task-test";

    /** 그룹과 그 그룹의 열린 공부방. 방은 아무도 앉지 않은 채로 열려 있다. */
    protected record TestRoom(long groupId, long roomId) {}

    @Autowired
    protected RoomService roomService;

    @Autowired
    protected RoomStateService roomState;

    @Autowired
    protected RoomCleanupService roomCleanup;

    @Autowired
    protected RoomRepository rooms;

    @Autowired
    protected TaskLeaseRepository leases;

    @Autowired
    private JdbcClient jdbc;

    protected RoomProbe probe;
    private GroupProbe groups;
    protected long owner;

    @BeforeEach
    void setUpBase() {
        probe = new RoomProbe(jdbc);
        groups = new GroupProbe(jdbc);
        owner = probe.insertUser();
        // 픽스처 태스크에도 살아 있는 리스를 준다 — 없으면 스윕이 매번 '리스 없는 고아' 경로로
        // 확정 멤버를 끊김 전환해, 테스트가 운영과 다른 경로를 검증하게 된다
        leases.register(TASK, Instant.now());
    }

    protected long user() {
        return probe.insertUser();
    }

    // 빈 방 만료를 다루는 테스트가 있어 아무도 앉기 전에 방을 먼저 연다
    protected TestRoom createRoom() {
        long groupId = groups.insertGroup(owner, "PUBLIC");
        long roomId = rooms.openGroupRoom(groupId, owner, Instant.now()).orElseThrow();
        return new TestRoom(groupId, roomId);
    }

    // 프로필 값이 중요하지 않은 테스트용 기본 join — 닉네임·목표는 join 시점에 호출자가 전달한다
    protected GroupRoomJoin join(long userId, TestRoom room) {
        return join(userId, room, "포메" + userId, null, null);
    }

    protected GroupRoomJoin join(long userId, TestRoom room, String nickname, String goal, String category) {
        // 같은 사람이 다시 들어오는 테스트가 많아 이미 멤버면 넣지 않는다
        jdbc.sql("""
                        insert into study_group_member (group_id, user_id, joined_at, joined_via)
                        select :groupId, :userId, now(), 'APPLICATION'
                         where not exists (select 1 from study_group_member
                                            where group_id = :groupId and user_id = :userId and left_at is null)""").param("groupId", room.groupId()).param("userId", userId).update();
        return roomService.joinGroupRoom(userId, room.groupId(), nickname, goal, category);
    }

    protected List<RoomMember> confirm(long roomId, long userId, String sessionId) {
        return roomService.confirmStomp(roomId, userId, sessionId, Instant.now(), TASK);
    }

    protected List<RoomMember> confirmOpenedAt(long roomId, long userId, String sessionId, Instant openedAt) {
        return roomService.confirmStomp(roomId, userId, sessionId, openedAt, TASK);
    }

    /** 지정한 방들의 AutoLeave만 돌려준다 — 트랜잭션 없는 다른 테스트가 커밋한 방의 만료가 섞이지 않게. 방을 안 주면 전부. */
    protected List<AutoLeave> cleanupAfter(long seconds, long... roomIds) {
        Instant sweepAt = Instant.now().plusSeconds(seconds);
        // 스윕 시각을 미래로 당겨 쓰므로 픽스처 리스의 heartbeat도 그 시각으로 맞춘다 — 운영에서
        // 참가자를 쥔 태스크는 스윕 순간에도 beat 중이다. 안 맞추면 자기 참가자를 스스로 회수한다
        leases.register(TASK, sweepAt);
        Set<Long> scope = Arrays.stream(roomIds).boxed().collect(Collectors.toSet());
        return roomCleanup.cleanupExpired(sweepAt).stream()
                .filter(al -> scope.isEmpty() || scope.contains(al.roomId()))
                .toList();
    }
}
