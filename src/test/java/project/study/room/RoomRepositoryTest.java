package project.study.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import project.study.TestcontainersConfiguration;
import project.study.room.entity.CloseReason;
import project.study.room.repository.RoomRepository;
import project.study.room.repository.RoomRepository.RoomRow;
import project.study.room.support.RoomProbe;
import project.study.user.account.UserDataFixture;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class RoomRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-09-09T00:00:00Z");

    @Autowired
    private RoomRepository rooms;

    @Autowired
    private UserDataFixture fixture;

    @Autowired
    private JdbcClient jdbc;

    private RoomProbe probe;
    private long owner;

    @BeforeEach
    void setUp() {
        probe = new RoomProbe(jdbc);
        owner = probe.insertUser();
    }

    @Test
    void 라이브_참가자가_없을_때만_닫힌다() {
        long roomId = fixture.seedRoom(owner);
        String code = probe.room(roomId).orElseThrow().inviteCode();
        jdbc.sql("insert into room_participations (room_id, user_id, reserved_at) values (:r, :u, :t)")
                .param("r", roomId)
                .param("u", owner)
                .param("t", java.sql.Timestamp.from(NOW))
                .update();

        assertThat(rooms.closeIfEmpty(roomId, code, CloseReason.LAST_LEFT, NOW)).isFalse();
        assertThat(rooms.isOpen(roomId)).isTrue();

        jdbc.sql("update room_participations set left_at = :t where room_id = :r")
                .param("t", java.sql.Timestamp.from(NOW))
                .param("r", roomId)
                .update();

        assertThat(rooms.closeIfEmpty(roomId, code, CloseReason.LAST_LEFT, NOW)).isTrue();
        assertThat(rooms.isOpen(roomId)).isFalse();
        assertThat(rooms.closeIfEmpty(roomId, code, CloseReason.LAST_LEFT, NOW))
                .as("이미 닫힌 방은 다시 닫히지 않는다(멱등)")
                .isFalse();
        assertThat(probe.room(roomId))
                .get()
                .extracting(RoomProbe.RoomRow::closeReason)
                .isEqualTo("LAST_LEFT");
    }

    @Test
    void 여러_방을_id_오름차순으로_잠근다() {
        long a = fixture.seedRoom(owner);
        long b = fixture.seedRoom(owner);

        List<RoomRow> locked = rooms.lockByIds(List.of(b, a));

        assertThat(locked).extracting(RoomRow::id).containsExactly(a, b);
        assertThat(rooms.lockById(a)).get().extracting(RoomRow::isOpen).isEqualTo(true);
        assertThat(rooms.lockById(999_999L)).isEmpty();
    }

    @Test
    void 빈_목록을_잠그면_빈_결과다() {
        assertThat(rooms.lockByIds(List.of())).isEmpty();
    }

    @Test
    void 참가자_없이_기한이_지난_열린_방만_빈_방_후보다() {
        long old = fixture.seedRoom(owner);
        probe.setCreatedAt(old, NOW.minusSeconds(601));
        probe.setCreatedAt(fixture.seedRoom(owner), NOW.minusSeconds(10));

        assertThat(rooms.findEmptyOpenRoomsCreatedBefore(NOW.minusSeconds(600)))
                .extracting(RoomRow::id)
                .containsExactly(old);
    }
}
