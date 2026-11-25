package com.sharedledger.domain.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.service.UserService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 미인증 계정 정리 (D-53). 한 번 실행할 때 할 일:
 * <ol>
 *   <li>기한이 곧 끝나는 새 가입 계정에 마지막 안내, 이 기능 전에 가입한 미인증 계정에 인증 요청을 한 번씩 보낸다</li>
 *   <li>기한이 지난 새 가입 계정을 탈퇴와 같은 방식으로 지운다 (이전 가입 계정은 지우지 않는다)</li>
 * </ol>
 * 계정마다 따로 트랜잭션을 쓰므로 한 계정이 실패해도 나머지는 계속한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnverifiedAccountCleanupService {

    private final UserRepository userRepository;
    private final EmailVerificationService emailVerificationService;
    private final UserService userService;
    private final EmailVerificationPolicy policy;
    private final EmailVerificationProperties properties;
    private final Clock clock;

    public record Result(int reminded, int deleted) {
    }

    public Result runOnce() {
        if (!policy.isRequired()) {
            return new Result(0, 0);
        }
        Instant now = clock.instant();
        PageRequest batch = PageRequest.of(0, properties.cleanupBatchSize());

        int reminded = 0;
        List<Long> toRemind = userRepository.findUnverifiedIdsToRemind(now, now.plus(properties.remindBefore()), batch);
        for (Long id : toRemind) {
            try {
                if (emailVerificationService.remindUnverified(id)) {
                    reminded++;
                }
            } catch (RuntimeException e) {
                log.error("미인증 계정 안내 실패: userId={}", id, e);
            }
        }

        int deleted = 0;
        for (Long id : userRepository.findExpiredUnverifiedIds(now, batch)) {
            try {
                if (userService.deleteExpiredUnverified(id)) {
                    deleted++;
                }
            } catch (RuntimeException e) {
                log.error("미인증 계정 삭제 실패: userId={}", id, e);
            }
        }

        if (reminded > 0 || deleted > 0) {
            log.info("미인증 계정 정리: 안내 {}건, 삭제 {}건", reminded, deleted);
        }
        return new Result(reminded, deleted);
    }
}
