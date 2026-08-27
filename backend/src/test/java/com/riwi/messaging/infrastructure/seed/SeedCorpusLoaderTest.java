package com.riwi.messaging.infrastructure.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.riwi.messaging.application.seed.SeedCorpus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SeedCorpusLoaderTest {

    private final SeedCorpusLoader loader = new SeedCorpusLoader(new ObjectMapper());

    @Test
    void parsesUsersChannelsAndMessagesFromSeedDataSection(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("seed.json");
        Files.writeString(file, """
                {
                  "entities": [],
                  "seed_data": {
                    "users": [
                      { "email": "carlos@riwi.co", "full_name": "Carlos Restrepo", "position": "Software Engineer" },
                      { "email": "ana@riwi.co", "full_name": "Ana Gomez" }
                    ],
                    "channels": [
                      { "name": "general", "type": "group", "members": ["carlos@riwi.co", "ana@riwi.co"] }
                    ],
                    "messages": [
                      { "channel": "general", "sender": "carlos@riwi.co", "content": "hola equipo" }
                    ]
                  }
                }
                """);

        SeedCorpus corpus = loader.load(file);

        assertEquals(2, corpus.users().size());
        assertEquals("carlos@riwi.co", corpus.users().get(0).email());
        assertEquals("Carlos Restrepo", corpus.users().get(0).fullName());
        assertEquals("Software Engineer", corpus.users().get(0).position());
        assertNull(corpus.users().get(1).position());

        assertEquals(1, corpus.channels().size());
        assertEquals("general", corpus.channels().get(0).name());
        assertEquals("group", corpus.channels().get(0).type());
        assertEquals(2, corpus.channels().get(0).members().size());

        assertEquals(1, corpus.messages().size());
        assertEquals("carlos@riwi.co", corpus.messages().get(0).sender());
        assertEquals("hola equipo", corpus.messages().get(0).content());
    }
}
