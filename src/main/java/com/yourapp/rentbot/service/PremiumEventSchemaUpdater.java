package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumEvent;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.LoggerFactory;

/** Hibernate schema update may leave an older varchar-enum CHECK in PostgreSQL. */
@Component
@DependsOn("entityManagerFactory")
public class PremiumEventSchemaUpdater implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public PremiumEventSchemaUpdater(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override @Transactional
    public void run(ApplicationArguments args) {
        var constraints = jdbc.queryForList("""
                select c.conname, pg_get_expr(c.conbin, c.conrelid) as expression
                from pg_constraint c
                join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
                where c.conrelid = to_regclass('premium_events') and c.contype = 'c'
                  and cardinality(c.conkey) = 1 and a.attname = 'type'
                """);
        LoggerFactory.getLogger(getClass()).info("Premium event schema checked constraints={} supportedTypes={}", constraints.size(), Arrays.toString(PremiumEvent.Type.values()));
        for (var constraint : constraints) {
            String expression = (String) constraint.get("expression");
            // Touch only the enum check, preserving its existing allowed values.
            if (expression == null || !expression.contains("'OPENED'")) continue;
            String missingValues = Arrays.stream(PremiumEvent.Type.values())
                    .map(type -> "'" + type.name() + "'")
                    .filter(value -> !expression.contains(value))
                    .collect(Collectors.joining(", "));
            if (missingValues.isEmpty()) continue;
            String name = "\"" + ((String) constraint.get("conname")).replace("\"", "\"\"") + "\"";
            jdbc.execute("ALTER TABLE premium_events DROP CONSTRAINT " + name);
            jdbc.execute("ALTER TABLE premium_events ADD CONSTRAINT " + name + " CHECK ((" + expression
                    + ") OR type IN (" + missingValues + "))");
            LoggerFactory.getLogger(getClass()).info("Premium event enum constraint updated constraint={} addedTypes={}",
                    constraint.get("conname"), missingValues);
        }
        updatePaymentStatus();
    }

    private void updatePaymentStatus() {
        var checks = jdbc.queryForList("""
                select c.conname, pg_get_expr(c.conbin, c.conrelid) as expression
                from pg_constraint c
                join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
                where c.conrelid = to_regclass('premium_payment_requests') and c.contype = 'c'
                  and cardinality(c.conkey) = 1 and a.attname = 'status'
                """);
        for (var check : checks) {
            String old = (String) check.get("expression");
            if (old == null || old.contains("'OPEN'") || !old.contains("'PENDING'")
                    || !old.contains("'APPROVED'") || !old.contains("'REJECTED'")
                    || !(old.contains("= ANY") || old.contains(" IN ("))) continue;
            String name = "\"" + check.get("conname").toString().replace("\"", "\"\"") + "\"";
            jdbc.execute("ALTER TABLE premium_payment_requests DROP CONSTRAINT " + name
                    + ", ADD CONSTRAINT " + name + " CHECK ((" + old + ") OR status = 'OPEN')");
        }
    }
}
