package project.study.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import project.study.TestcontainersConfiguration;
import project.study.common.exception.ConflictException;
import project.study.room.support.RoomProbe;
import project.study.room.support.RoomTestBase;

/** 전역 락 없이도 DB 제약·유저 락·방 행 락이 불변식을 지키는지 — 실제 스레드로 확인한다. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RoomConcurrencyTest extends RoomTestBase {

    private static <T> List<T> runAll(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<T>> futures = pool.invokeAll(tasks);
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) results.add(f.get());
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void 스무_명이_동시에_들어와도_정확히_여섯_명만_자리를_얻는다() throws Exception {
        TestRoom group = createRoom();
        long roomId = group.roomId();
        List<Callable<Boolean>> joins = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long userId = user();
            joins.add(() -> {
                try {
                    join(userId, group);
                    return true;
                } catch (ConflictException e) {
                    return false;
                }
            });
        }

        List<Boolean> results = runAll(joins);

        assertThat(results.stream().filter(Boolean::booleanValue).count()).isEqualTo(6);
        assertThat(probe.countLive(roomId)).isEqualTo(6);
    }

    @Test
    void 같은_유저가_두_방에_동시에_들어가도_라이브_자리는_하나다() throws Exception {
        TestRoom groupA = createRoom();
        TestRoom groupB = createRoom();
        long userId = user();

        runAll(List.<Callable<Boolean>>of(() -> join(userId, groupA) != null, () -> join(userId, groupB) != null));

        List<RoomProbe.Participation> rows = probe.participationsOfUser(userId);
        assertThat(rows.stream().filter(r -> r.leftAt() == null)).hasSize(1);
    }
}
