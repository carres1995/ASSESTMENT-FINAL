package com.riwi.messaging.infrastructure.seed;

import com.riwi.messaging.application.seed.SeedCorpus;
import com.riwi.messaging.application.seed.SeedUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Path;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SeedRunnerTest {

    @Test
    void doesNothingWithoutSeedFlag() throws Exception {
        SeedCorpusLoader loader = mock(SeedCorpusLoader.class);
        SeedUseCase seedUseCase = mock(SeedUseCase.class);
        ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
        SeedRunner runner = new SeedRunner(loader, seedUseCase, "seed.json", context);

        runner.run(new DefaultApplicationArguments());

        verifyNoInteractions(loader, seedUseCase);
    }

    @Test
    void loadsCorpusFromConfiguredPathAndDelegatesToSeedUseCase() throws Exception {
        SeedCorpusLoader loader = mock(SeedCorpusLoader.class);
        SeedUseCase seedUseCase = mock(SeedUseCase.class);
        ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
        SeedCorpus corpus = new SeedCorpus(List.of(), List.of(), List.of());
        SeedUseCase.SeedResult expected = new SeedUseCase.SeedResult(1, 2, 3, 4);
        when(loader.load(Path.of("custom-seed.json"))).thenReturn(corpus);
        when(seedUseCase.run(corpus)).thenReturn(expected);
        SeedRunner runner = new SeedRunner(loader, seedUseCase, "custom-seed.json", context);

        SeedUseCase.SeedResult actual = runner.seedCorpus();

        verify(seedUseCase).run(corpus);
        org.junit.jupiter.api.Assertions.assertEquals(expected, actual);
    }
}
