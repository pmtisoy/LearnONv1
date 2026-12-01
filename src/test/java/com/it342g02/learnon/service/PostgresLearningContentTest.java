package com.it342g02.learnon.service;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Runs the learning-content contract against a migrated, disposable local Postgres database. */
@EnabledIfEnvironmentVariable(
        named = "LEARNON_POSTGRES_TEST_URL",
        matches = "jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/learnon_test")
class PostgresLearningContentTest extends LearningContentServiceTest {

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("LEARNON_POSTGRES_TEST_URL"));
        properties.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        properties.add("spring.datasource.username", () -> "learnon_app");
        properties.add("spring.datasource.password", () -> System.getenv("LEARNON_POSTGRES_TEST_PASSWORD"));
        properties.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        properties.add("spring.jpa.properties.hibernate.default_schema", () -> "learnon");
    }
}
