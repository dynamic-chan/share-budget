package com.sharedledger.domain.transaction.repository;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionType;

import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;

/**
 * 거래 목록 조건({@link TransactionSpecs})에 맞는 거래의 유형별 건수·합계.
 * 조건은 목록과 같은 Specification 을 그대로 받으므로 호출하는 쪽은 반드시 {@link TransactionSpecs#visibleIn} 을 포함해야 한다.
 */
@Repository
@RequiredArgsConstructor
public class TransactionTotalsRepository {

    private final EntityManager em;

    public record TypeTotal(TransactionType type, BigDecimal total, Long count) {
    }

    public List<TypeTotal> totalsByType(Specification<Transaction> spec) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<TypeTotal> query = cb.createQuery(TypeTotal.class);
        Root<Transaction> root = query.from(Transaction.class);
        query.select(cb.construct(TypeTotal.class, root.get("type"), cb.sum(root.<BigDecimal>get("amount")), cb.count(root)))
                .where(spec.toPredicate(root, query, cb))
                .groupBy(root.get("type"));
        return em.createQuery(query).getResultList();
    }
}
