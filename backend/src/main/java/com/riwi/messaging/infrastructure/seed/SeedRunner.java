package com.riwi.messaging.infrastructure.seed;

import com.riwi.messaging.application.seed.SeedUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;

@Component
public class SeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedRunner.class);

    private final SeedCorpusLoader loader;
    private final SeedUseCase seedUseCase;
    private final Path seedPath;
    private final ConfigurableApplicationContext context;

    public SeedRunner(
            SeedCorpusLoader loader,
            SeedUseCase seedUseCase,
            @Value("${app.seed.path:../seed.json}") String seedPath,
            ConfigurableApplicationContext context) {
        this.loader = loader;
        this.seedUseCase = seedUseCase;
        this.seedPath = Path.of(seedPath);
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (!args.containsOption("seed")) {
            return;
        }
        SeedUseCase.SeedResult result = seedCorpus();
        log.info("Seed complete: {} users created, {} channels created, {} members added, {} messages created",
                result.usersCreated(), result.channelsCreated(), result.membersAdded(), result.messagesCreated());
        System.exit(SpringApplication.exit(context, () -> 0));
    }

    SeedUseCase.SeedResult seedCorpus() throws IOException {
        return seedUseCase.run(loader.load(seedPath));
    }
}
