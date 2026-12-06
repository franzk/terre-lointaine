package fr.tlne.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class LoginThrottleTests {

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-06T08:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void blocksAnAddressAfterTooManyAttemptsThenRecovers() {
        MutableClock clock = new MutableClock();
        LoginThrottle throttle = new LoginThrottle(clock);
        for (int i = 0; i < LoginThrottle.MAX_PER_IP; i++) {
            assertThat(throttle.tryAcquire("a", false)).isNotNull();
        }
        assertThat(throttle.tryAcquire("a", false)).isNull();
        assertThat(throttle.tryAcquire("a", true)).isNull();
        assertThat(throttle.tryAcquire("b", false)).isNotNull();

        clock.now = clock.now.plus(LoginThrottle.WINDOW).plus(Duration.ofSeconds(1));
        assertThat(throttle.tryAcquire("a", false)).isNotNull();
    }

    @Test
    void successfulAttemptsAreGivenBack() {
        LoginThrottle throttle = new LoginThrottle(new MutableClock());
        for (int i = 0; i < LoginThrottle.MAX_PER_IP * 3; i++) {
            LoginThrottle.Attempt attempt = throttle.tryAcquire("a", false);
            assertThat(attempt).isNotNull();
            throttle.release(attempt);
        }
    }

    @Test
    void globalCapSparesKnownDevices() {
        LoginThrottle throttle = new LoginThrottle(new MutableClock());
        for (int i = 0; i < LoginThrottle.MAX_GLOBAL; i++) {
            assertThat(throttle.tryAcquire("ip-" + i, false)).isNotNull();
        }
        assertThat(throttle.tryAcquire("nouvelle", false)).isNull();
        assertThat(throttle.tryAcquire("telephone", true)).isNotNull();
    }

    @Test
    void concurrentBurstsCannotExceedTheLimit() throws Exception {
        LoginThrottle throttle = new LoginThrottle(new MutableClock());
        int threads = 200;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return throttle.tryAcquire("rafale", false) != null;
                }));
            }
            start.countDown();
            int granted = 0;
            for (Future<Boolean> result : results) if (result.get()) granted++;
            assertThat(granted).isEqualTo(LoginThrottle.MAX_PER_IP);
        }
    }
}
