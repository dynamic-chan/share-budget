package com.sharedledger.domain.user.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.sharedledger.domain.user.entity.UserSetting;

public interface UserSettingRepository extends JpaRepository<UserSetting, Long> {
}
