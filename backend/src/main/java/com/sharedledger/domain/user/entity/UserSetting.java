package com.sharedledger.domain.user.entity;

import com.sharedledger.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 사용자 설정 (users 와 1:1, PK = user_id) */
@Getter
@Entity
@Table(name = "user_settings")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserSetting extends BaseTimeEntity {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "default_book_id")
    private Long defaultBookId;

    /** 0=일요일 ~ 6=토요일 */
    @Column(name = "week_start_day", nullable = false)
    private int weekStartDay;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Theme theme;

    @Column(name = "notify_new_transaction", nullable = false)
    private boolean notifyNewTransaction;

    @Column(name = "notify_budget_exceeded", nullable = false)
    private boolean notifyBudgetExceeded;

    @Column(name = "notify_settlement", nullable = false)
    private boolean notifySettlement;

    public static UserSetting defaults(Long userId) {
        UserSetting setting = new UserSetting();
        setting.userId = userId;
        setting.weekStartDay = 0;
        setting.theme = Theme.SYSTEM;
        setting.notifyNewTransaction = true;
        setting.notifyBudgetExceeded = true;
        setting.notifySettlement = true;
        return setting;
    }

    public void changeDefaultBook(Long bookId) {
        this.defaultBookId = bookId;
    }

    public void update(int weekStartDay, Theme theme, boolean notifyNewTransaction,
                       boolean notifyBudgetExceeded, boolean notifySettlement) {
        this.weekStartDay = weekStartDay;
        this.theme = theme;
        this.notifyNewTransaction = notifyNewTransaction;
        this.notifyBudgetExceeded = notifyBudgetExceeded;
        this.notifySettlement = notifySettlement;
    }
}
