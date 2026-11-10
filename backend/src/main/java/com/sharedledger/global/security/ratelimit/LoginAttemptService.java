package com.sharedledger.global.security.ratelimit;

import java.time.Duration;
import java.util.Optional;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.error.TooManyRequestsException;

/**
 * 로그인 실패 누적에 따른 일시 잠금 (D-29).
 * <ul>
 *   <li>(계정, IP) 기준 연속 실패 → 잠금: 한 곳에서의 비밀번호 대입 차단</li>
 *   <li>계정 기준 전체 실패 → 잠금: 여러 IP 로 나눈 분산 대입 차단 (기준을 높게 두어 남의 계정을 쉽게 잠그지 못하게 함)</li>
 *   <li>없는 이메일도 똑같이 센다 — 잠금 응답으로 가입 여부를 알 수 없게</li>
 *   <li>로그인 성공 시 (계정, IP) 기록만 초기화한다</li>
 * </ul>
 */
@Component
public class LoginAttemptService {

    private final FixedWindowCounter counter;
    private final AuthLimitProperties.LoginLock policy;

    public LoginAttemptService(FixedWindowCounter authLimitCounter, AuthLimitProperties properties) {
        this.counter = authLimitCounter;
        this.policy = properties.loginLock();
    }

    /** 잠겨 있으면 429 (비밀번호를 확인하기 전에 호출) */
    public void checkAllowed(String email, String ip) {
        Optional<Duration> wait = Stream.of(pairKey(email, ip), accountKey(email))
                .map(counter::blockedFor)
                .flatMap(Optional::stream)
                .max(Duration::compareTo);
        if (wait.isPresent()) {
            throw new TooManyRequestsException(ErrorCode.LOGIN_TEMPORARILY_LOCKED, wait.get());
        }
    }

    /** 실패 기록. 허용 횟수에 도달하면 다음 시도부터 잠긴다 */
    public void recordFailure(String email, String ip) {
        counter.hit(pairKey(email, ip), policy.maxFailuresPerIp() - 1, policy.window(), policy.lockDuration());
        counter.hit(accountKey(email), policy.maxFailuresPerAccount() - 1, policy.window(), policy.lockDuration());
    }

    public void recordSuccess(String email, String ip) {
        counter.reset(pairKey(email, ip));
    }

    /**
     * 비밀번호 재설정 성공: 계정 전체 잠금과 재설정한 IP 의 잠금을 푼다.
     * 다른 IP 의 (계정, IP) 잠금은 그대로 둔다 — 대입하던 쪽이 새 비밀번호로 곧바로 다시 시도하지 못하게.
     */
    public void clearAfterPasswordReset(String email, String ip) {
        counter.reset(accountKey(email));
        counter.reset(pairKey(email, ip));
    }

    private static String pairKey(String email, String ip) {
        return "login:pair:" + email + "|" + ip;
    }

    private static String accountKey(String email) {
        return "login:account:" + email;
    }
}
