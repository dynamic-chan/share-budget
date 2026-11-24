package com.sharedledger.global.security.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.global.security.ErrorResponseWriter;
import com.sharedledger.support.MutableClock;

/** 고정 구간 카운터와 IP 제한 필터 (D-29) */
class RateLimitUnitTest {

    private final MutableClock clock = new MutableClock();
    private final FixedWindowCounter counter = new FixedWindowCounter(clock);

    @Test
    void 한도를_넘으면_차단하고_차단_시간이_지나면_풀린다() {
        for (int i = 0; i < 3; i++) {
            assertThat(counter.hit("k", 3, Duration.ofMinutes(1), Duration.ofMinutes(5))).isEmpty();
        }
        assertThat(counter.hit("k", 3, Duration.ofMinutes(1), Duration.ofMinutes(5))).hasValue(Duration.ofMinutes(5));
        assertThat(counter.blockedFor("k")).isPresent();

        clock.advance(Duration.ofMinutes(5).plusSeconds(1));

        assertThat(counter.blockedFor("k")).isEmpty();
        assertThat(counter.hit("k", 3, Duration.ofMinutes(1), Duration.ofMinutes(5))).isEmpty();
    }

    @Test
    void 구간이_지나면_횟수가_다시_시작된다() {
        counter.hit("k", 2, Duration.ofMinutes(1), Duration.ofMinutes(1));
        counter.hit("k", 2, Duration.ofMinutes(1), Duration.ofMinutes(1));
        clock.advance(Duration.ofSeconds(61));

        assertThat(counter.hit("k", 2, Duration.ofMinutes(1), Duration.ofMinutes(1))).isEmpty();
    }

    @Test
    void 키마다_따로_센다() {
        counter.hit("a", 1, Duration.ofMinutes(1), Duration.ofMinutes(1));
        assertThat(counter.hit("a", 1, Duration.ofMinutes(1), Duration.ofMinutes(1))).isPresent();
        assertThat(counter.hit("b", 1, Duration.ofMinutes(1), Duration.ofMinutes(1))).isEmpty();
    }

    @Test
    void IP_제한_필터는_한도를_넘으면_429와_Retry_After를_준다() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(counter, new ErrorResponseWriter(new ObjectMapper()),
                new AuthLimitProperties(new AuthLimitProperties.LoginLock(5, 20, Duration.ofMinutes(15), Duration.ofMinutes(15)),
                        new AuthLimitProperties.RateLimit(true, 2, 2, 2, 2, 2, 2)));

        assertThat(login(filter, "10.0.0.1").getStatus()).isEqualTo(200);
        assertThat(login(filter, "10.0.0.1").getStatus()).isEqualTo(200);
        MockHttpServletResponse blocked = login(filter, "10.0.0.1");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("60");
        assertThat(blocked.getContentAsString()).contains("TOO_MANY_REQUESTS");

        // 다른 IP 와 제한 대상이 아닌 경로는 영향 없음
        assertThat(login(filter, "10.0.0.2").getStatus()).isEqualTo(200);
        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/api/v1/books");
        other.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse otherResponse = new MockHttpServletResponse();
        filter.doFilter(other, otherResponse, new MockFilterChain());
        assertThat(otherResponse.getStatus()).isEqualTo(200);
    }

    @Test
    void 글자를_퍼센트_인코딩한_주소도_같은_한도로_센다() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(counter, new ErrorResponseWriter(new ObjectMapper()),
                new AuthLimitProperties(new AuthLimitProperties.LoginLock(5, 20, Duration.ofMinutes(15), Duration.ofMinutes(15)),
                        new AuthLimitProperties.RateLimit(true, 2, 2, 2, 2, 2, 2)));

        assertThat(login(filter, "10.0.0.1").getStatus()).isEqualTo(200);
        // 스프링은 "%6Cogin" 을 "login" 으로 풀어 로그인 API 로 보낸다 → 같은 규칙으로 세야 한다
        assertThat(request(filter, "POST", "/api/v1/auth/%6Cogin", "10.0.0.1").getStatus()).isEqualTo(200);
        assertThat(request(filter, "POST", "/api/v1/auth/%6c%6f%67%69%6e", "10.0.0.1").getStatus()).isEqualTo(429);
    }

    @Test
    void 끝난_항목은_정리해_메모리가_계속_늘지_않는다() {
        for (int i = 0; i < 10_000; i++) {
            counter.hit("old:" + i, 5, Duration.ofMinutes(1), Duration.ofMinutes(1));
        }
        assertThat(counter.size()).isEqualTo(10_000);
        clock.advance(Duration.ofMinutes(2));

        counter.hit("new", 5, Duration.ofMinutes(1), Duration.ofMinutes(1));

        assertThat(counter.size()).isEqualTo(1);
    }

    @Test
    void 상한을_넘으면_차단은_남기고_진행_중인_횟수만_비운다() {
        counter.hit("blocked", 0, Duration.ofMinutes(1), Duration.ofMinutes(30));
        for (int i = 0; i < FixedWindowCounter.MAX_ENTRIES; i++) {
            counter.hit("ip:" + i, 5, Duration.ofMinutes(1), Duration.ofMinutes(1));
        }

        counter.hit("trigger", 5, Duration.ofMinutes(1), Duration.ofMinutes(1));

        assertThat(counter.size()).isLessThanOrEqualTo(2);
        assertThat(counter.blockedFor("blocked")).isPresent();
    }

    private static MockHttpServletResponse request(AuthRateLimitFilter filter, String method, String uri, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private static MockHttpServletResponse login(AuthRateLimitFilter filter, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
