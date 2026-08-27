package com.riwi.messaging.infrastructure.seed;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.riwi.messaging.application.seed.SeedCorpus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

@Component
public class SeedCorpusLoader {

    private final ObjectMapper objectMapper;

    public SeedCorpusLoader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public SeedCorpus load(Path path) throws IOException {
        RawSeedFile raw = objectMapper.readValue(path.toFile(), RawSeedFile.class);
        RawSeedData data = raw.seedData();
        return new SeedCorpus(
                data.users().stream()
                        .map(u -> new SeedCorpus.SeedUser(u.email(), u.fullName(), u.position()))
                        .toList(),
                data.channels().stream()
                        .map(c -> new SeedCorpus.SeedChannel(c.name(), c.type(), c.members()))
                        .toList(),
                data.messages().stream()
                        .map(m -> new SeedCorpus.SeedMessage(m.channel(), m.sender(), m.content()))
                        .toList());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record RawSeedFile(@JsonProperty("seed_data") RawSeedData seedData) {
    }

    private record RawSeedData(List<RawUser> users, List<RawChannel> channels, List<RawMessage> messages) {
    }

    private record RawUser(String email, @JsonProperty("full_name") String fullName, String position) {
    }

    private record RawChannel(String name, String type, List<String> members) {
    }

    private record RawMessage(String channel, String sender, String content) {
    }
}
