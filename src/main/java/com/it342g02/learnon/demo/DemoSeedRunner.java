package com.it342g02.learnon.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Component;

/** Explicit startup opt-in only; never exposed through an HTTP endpoint. */
@Component
@Profile("demo")
public class DemoSeedRunner implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DemoSeedRunner.class);
    private final DemoSeedService seeds;
    private final ConfigurableEnvironment environment;

    public DemoSeedRunner(DemoSeedService seeds, ConfigurableEnvironment environment) {
        this.seeds = seeds;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Read the process environment, not a command-line argument or checked-in property.
        Object password = environment.getSystemEnvironment().get("LEARNON_DEMO_PASSWORD");
        DemoSeedService.Outcome outcome = seeds.seed(password instanceof String value ? value : null);
        // The separate transactional service has committed before either message is emitted.
        if (outcome == DemoSeedService.Outcome.CREATED) {
            LOG.info("LearnOn demo dataset created. Account details and walkthrough: docs/DEMO.md");
        } else {
            LOG.info("LearnOn demo dataset already complete; no changes made.");
        }
    }
}
