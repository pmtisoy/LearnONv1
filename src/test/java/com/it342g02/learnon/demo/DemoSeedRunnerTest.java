package com.it342g02.learnon.demo;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DemoSeedRunnerTest {
    @Test
    void runnerRequiresTheDemoProfile() {
        ApplicationContextRunner context = new ApplicationContextRunner()
                .withBean(DemoSeedService.class, () -> mock(DemoSeedService.class))
                .withUserConfiguration(DemoSeedRunner.class);
        context.run(application -> assertEquals(0, application.getBeansOfType(DemoSeedRunner.class).size()));
        context.withPropertyValues("spring.profiles.active=demo")
                .run(application -> assertEquals(1, application.getBeansOfType(DemoSeedRunner.class).size()));
    }

    @Test
    void readsPasswordOnlyFromProcessEnvironment() {
        String password = UUID.randomUUID().toString();
        ConfigurableEnvironment environment = mock(ConfigurableEnvironment.class);
        when(environment.getSystemEnvironment()).thenReturn(Map.of("LEARNON_DEMO_PASSWORD", password));
        DemoSeedService seeds = mock(DemoSeedService.class);
        when(seeds.seed(password)).thenReturn(DemoSeedService.Outcome.CREATED);
        new DemoSeedRunner(seeds, environment).run(new DefaultApplicationArguments());
        verify(seeds).seed(password);
        verify(environment).getSystemEnvironment();
        verifyNoMoreInteractions(environment);
    }

    @Test
    void propagatesMissingPasswordFailureAndDoesNotUsePropertyFallback() {
        ConfigurableEnvironment environment = mock(ConfigurableEnvironment.class);
        when(environment.getSystemEnvironment()).thenReturn(Map.of());
        DemoSeedService seeds = mock(DemoSeedService.class);
        when(seeds.seed(null)).thenThrow(new IllegalStateException("Missing demo password"));
        assertThrows(IllegalStateException.class,
                () -> new DemoSeedRunner(seeds, environment).run(new DefaultApplicationArguments()));
        verify(seeds).seed(null);
        verify(environment).getSystemEnvironment();
        verifyNoMoreInteractions(environment);
    }
}
