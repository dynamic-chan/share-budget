package com.sharedledger;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.sharedledger.support.IntegrationTest;

@IntegrationTest
class SharedLedgerApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void contextLoadsAndFlywayCreatesLedgerSchema() {
        Integer schemaCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'ledger'", Integer.class);
        Integer historyTable = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables "
                        + "WHERE table_schema = 'ledger' AND table_name = 'flyway_schema_history'", Integer.class);

        assertThat(schemaCount).isEqualTo(1);
        assertThat(historyTable).isEqualTo(1);
    }

    @Test
    void runsOnPostgres17() {
        String version = jdbcTemplate.queryForObject("SHOW server_version", String.class);
        assertThat(version).startsWith("17.");
    }
}
