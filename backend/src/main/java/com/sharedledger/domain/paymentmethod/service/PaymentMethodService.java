package com.sharedledger.domain.paymentmethod.service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.paymentmethod.dto.PaymentMethodDtos.PaymentMethodResponse;
import com.sharedledger.domain.paymentmethod.dto.PaymentMethodDtos.SaveRequest;
import com.sharedledger.domain.paymentmethod.entity.PaymentMethod;
import com.sharedledger.domain.paymentmethod.repository.PaymentMethodRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 결제 수단 (D-16): 시스템 기본 + 가계부별 추가(ADMIN). 사용자 개인 카드 목록을 노출하지 않는다. */
@Service
@RequiredArgsConstructor
public class PaymentMethodService {

    private final PaymentMethodRepository paymentMethodRepository;
    private final BookAccessService bookAccessService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<PaymentMethodResponse> list(Long bookId, Long userId) {
        bookAccessService.requireMember(bookId, userId);
        return paymentMethodRepository.findAvailableForBook(bookId).stream().map(PaymentMethodResponse::from).toList();
    }

    @Transactional
    public PaymentMethodResponse create(Long bookId, Long userId, SaveRequest request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        String name = request.name().trim();
        requireUniqueName(bookId, name, null);
        return PaymentMethodResponse.from(paymentMethodRepository.save(PaymentMethod.custom(admin.getBook(),
                request.kind(), name, request.sortOrder() == null ? 500 : request.sortOrder())));
    }

    @Transactional
    public PaymentMethodResponse update(Long bookId, Long methodId, Long userId, SaveRequest request) {
        bookAccessService.requireAdmin(bookId, userId);
        PaymentMethod method = customOf(bookId, methodId);
        String name = request.name().trim();
        requireUniqueName(bookId, name, methodId);
        method.update(request.kind(), name, request.sortOrder() == null ? method.getSortOrder() : request.sortOrder());
        return PaymentMethodResponse.from(method);
    }

    @Transactional
    public void delete(Long bookId, Long methodId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        customOf(bookId, methodId).markDeleted(clock.instant());
    }

    @Transactional(readOnly = true)
    public PaymentMethod requireUsable(Long bookId, Long methodId) {
        return paymentMethodRepository.findById(methodId)
                .filter(p -> !p.isDeleted() && (p.isSystem() || p.getBook().getId().equals(bookId)))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_PAYMENT_METHOD));
    }

    /** 다른 가계부의 결제 수단에 해당하는 이 가계부의 결제 수단 (거래 옮기기, D-34). 없으면 빈 값 */
    @Transactional(readOnly = true)
    public Optional<PaymentMethod> matchInBook(Long bookId, PaymentMethod source) {
        if (source == null) return Optional.empty();
        if (source.isSystem()) return source.isDeleted() ? Optional.empty() : Optional.of(source);
        return paymentMethodRepository.findAvailableForBook(bookId).stream()
                .filter(p -> p.getName().equalsIgnoreCase(source.getName()))
                .findFirst();
    }

    private PaymentMethod customOf(Long bookId, Long methodId) {
        return paymentMethodRepository.findById(methodId)
                .filter(p -> !p.isDeleted() && !p.isSystem() && p.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_METHOD_NOT_FOUND));
    }

    private void requireUniqueName(Long bookId, String name, Long excludeId) {
        boolean clash = paymentMethodRepository.findAvailableForBook(bookId).stream()
                .anyMatch(p -> p.getName().equalsIgnoreCase(name) && !p.getId().equals(excludeId));
        if (clash) {
            throw new BusinessException(ErrorCode.DUPLICATE_NAME, "같은 이름의 결제 수단이 이미 있습니다.");
        }
    }
}
