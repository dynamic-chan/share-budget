package com.sharedledger.domain.user.dto;

import com.sharedledger.domain.user.entity.Theme;
import com.sharedledger.domain.user.entity.UserSetting;

public record UserSettingsResponse(
        Long defaultBookId,
        int weekStartDay,
        Theme theme,
        boolean notifyNewTransaction,
        boolean notifyBudgetExceeded,
        boolean notifySettlement
) {

    public static UserSettingsResponse from(UserSetting s) {
        return new UserSettingsResponse(s.getDefaultBookId(), s.getWeekStartDay(), s.getTheme(),
                s.isNotifyNewTransaction(), s.isNotifyBudgetExceeded(), s.isNotifySettlement());
    }
}
