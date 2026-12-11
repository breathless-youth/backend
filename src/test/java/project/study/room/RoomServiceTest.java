package project.study.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;
import project.study.TestcontainersConfiguration;
import project.study.common.exception.ConflictException;
import project.study.room.service.RoomService.GroupRoomJoin;
import project.study.room.service.RoomService.LeaveResult;
import project.study.room.support.RoomProbe;
import project.study.room.support.RoomTestBase;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class RoomServiceTest extends RoomTestBase {

    @Test
    void 그룹_공부방에_입장하면_참가자가_추가된다() {
        TestRoom group = createRoom();
        long userId = user();

        GroupRoomJoin result = join(userId, group);

        assertThat(result.response().graceRejoin()).isFalse();
        assertThat(result.autoLeave()).isNull();
        assertThat(roomState.getRoomIdForUser(userId))
                .isEqualTo(result.response().roomId());
        assertThat(probe.participation(result.response().roomId(), userId))
                .get()
                .extracting(RoomProbe.Participation::stompConfirmed)
                .isEqualTo(false);
    }

    @Test
    void 정원_6명_초과_시_ConflictException이_발생한다() {
        TestRoom group = createRoom();
        for (int i = 0; i < 6; i++) {
            join(user(), group);
        }

        long seventh = user();
        assertThatThrownBy(() -> join(seventh, group)).isInstanceOf(ConflictException.class);
    }

    @Test
    void 다른_방에_있으면_자동_퇴장_후_새_방에_입장한다() {
        TestRoom groupA = createRoom();
        TestRoom groupB = createRoom();
        long userId = user();
        long roomA = join(userId, groupA).response().roomId();
        join(user(), groupA); // roomA가 소멸하지 않도록 다른 참가자 유지

        GroupRoomJoin result = join(userId, groupB);

        assertThat(result.autoLeave()).isNotNull();
        assertThat(result.autoLeave().roomId()).isEqualTo(roomA);
        assertThat(roomState.getRoomIdForUser(userId))
                .isEqualTo(result.response().roomId());
        assertThat(rooms.isOpen(roomA)).isTrue();
    }

    @Test
    void 확정된_뒤_방을_옮기면_옛_방_이력에_SWITCHED_ROOM이_남는다() {
        TestRoom groupA = createRoom();
        TestRoom groupB = createRoom();
        long userId = user();
        long roomA = join(userId, groupA).response().roomId();
        confirm(roomA, userId, "s1");

        join(userId, groupB);

        RoomProbe.Participation history = probe.participation(roomA, userId).orElseThrow();
        assertThat(history.leftAt()).isNotNull();
        assertThat(history.leaveReason()).isEqualTo("SWITCHED_ROOM");
        assertThat(rooms.isOpen(roomA)).as("마지막 1명이 옮겨 갔으니 옛 방은 닫힌다").isFalse();
    }

    @Test
    void 남은_인원이_있으면_방이_유지된다() {
        TestRoom group = createRoom();
        long userId = user();
        long roomId = join(userId, group).response().roomId();
        join(user(), group);

        LeaveResult result = roomService.leave(roomId, userId);

        assertThat(result).isEqualTo(new LeaveResult(true, true));
        assertThat(roomService.roomExists(roomId)).isTrue();
        assertThat(roomService.leave(roomId, userId)).as("두 번째 퇴장은 없음").isEqualTo(LeaveResult.NONE);
    }

    @Test
    void 확정된_참가자의_퇴장은_left_at과_사유와_마지막_순공초를_남긴다() {
        TestRoom group = createRoom();
        long userId = user();
        long roomId = join(userId, group).response().roomId();
        confirm(roomId, userId, "s1");
        roomState.updateState(roomId, userId, "s1", null, null, 1500);

        roomService.leave(roomId, userId);

        RoomProbe.Participation history = probe.participation(roomId, userId).orElseThrow();
        assertThat(history.joinedAt()).isNotNull();
        assertThat(history.leftAt()).isNotNull();
        assertThat(history.leaveReason()).isEqualTo("EXPLICIT");
        assertThat(history.focusSec()).isEqualTo(1500);
    }

    @Test
    void 확정_없는_예약은_퇴장_시_이력_없이_지워진다() {
        TestRoom group = createRoom();
        long userId = user();
        long roomId = join(userId, group).response().roomId();

        roomService.leave(roomId, userId);

        assertThat(probe.participation(roomId, userId)).isEmpty();
    }

    @Test
    void 유예_기간_내_재입장하면_graceRejoin이_true다() {
        TestRoom group = createRoom();
        long userId = user();
        long roomId = join(userId, group).response().roomId();
        confirm(roomId, userId, "session-1");
        roomState.updateState(roomId, userId, "session-1", true, null, null);
        roomService.handleDisconnect("session-1");

        GroupRoomJoin result = join(userId, group);

        assertThat(result.response().graceRejoin()).isTrue();
        assertThat(result.response().cameraOn()).isTrue();
        assertThat(probe.participation(roomId, userId))
                .get()
                .extracting(RoomProbe.Participation::stompConfirmed)
                .as("복귀는 예약 상태로 되돌려 30초 안에 다시 구독하게 한다")
                .isEqualTo(false);
    }

    @Test
    void 대상_방이_가득_차면_기존_방_자리를_잃지_않는다() {
        TestRoom groupA = createRoom();
        TestRoom groupB = createRoom();
        long userId = user();
        long roomA = join(userId, groupA).response().roomId();
        for (int i = 0; i < 6; i++) {
            join(user(), groupB);
        }

        assertThatThrownBy(() -> join(userId, groupB)).isInstanceOf(ConflictException.class);
        assertThat(roomState.getRoomIdForUser(userId)).isEqualTo(roomA);
    }
}
