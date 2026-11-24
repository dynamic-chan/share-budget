package com.sharedledger.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import io.zonky.test.db.AutoConfigureEmbeddedDatabase;
import io.zonky.test.db.AutoConfigureEmbeddedDatabase.DatabaseProvider;
import io.zonky.test.db.AutoConfigureEmbeddedDatabase.DatabaseType;

/**
 * 통합 테스트 공통 설정.
 * Docker 없이 실제 PostgreSQL 17 바이너리(Zonky)로 DataSource 를 대체하고 Flyway 마이그레이션을 적용한다.
 * 같은 설정을 쓰는 테스트끼리 Spring 컨텍스트와 DB 를 공유한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@AutoConfigureEmbeddedDatabase(type = DatabaseType.POSTGRES, provider = DatabaseProvider.EMBEDDED)
@Import({TestClockConfig.class, FakeOAuthConfig.class, TestEmailVerificationConfig.class})
public @interface IntegrationTest {
}
