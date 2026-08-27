package com.riwi.messaging.application.seed;

import com.riwi.messaging.AbstractIntegrationTest;
import com.riwi.messaging.application.seed.SeedCorpus.SeedChannel;
import com.riwi.messaging.application.seed.SeedCorpus.SeedMessage;
import com.riwi.messaging.application.seed.SeedCorpus.SeedUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class SeedUseCaseTest extends AbstractIntegrationTest {

    @Autowired
    private SeedUseCase seedUseCase;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private SeedCorpus corpusFor(String suffix) {
        String alice = "seed-alice-" + suffix + "@riwi.co";
        String bob = "seed-bob-" + suffix + "@riwi.co";
        String channel = "seed-general-" + suffix;
        return new SeedCorpus(
                List.of(
                        new SeedUser(alice, "Alice Seed", "Engineer"),
                        new SeedUser(bob, "Bob Seed", "Manager")),
                List.of(new SeedChannel(channel, "group", List.of(alice, bob))),
                List.of(new SeedMessage(channel, alice, "hello from seed")));
    }

    @Test
    void firstRunCreatesUsersChannelsMembersAndMessages() {
        SeedCorpus corpus = corpusFor("first");

        SeedUseCase.SeedResult result = seedUseCase.run(corpus);

        assertEquals(2, result.usersCreated());
        assertEquals(1, result.channelsCreated());
        assertEquals(1, result.membersAdded());
        assertEquals(1, result.messagesCreated());

        assertEquals(1, countUsersByEmail(corpus.users().get(0).email()));
        assertEquals(1, countUsersByEmail(corpus.users().get(1).email()));
        assertEquals(1, countChannelsByName(corpus.channels().get(0).name()));
        assertEquals(1, countMessagesInChannel(corpus.channels().get(0).name()));
    }

    @Test
    void secondRunIsIdempotent() {
        SeedCorpus corpus = corpusFor("idempotent");
        seedUseCase.run(corpus);

        SeedUseCase.SeedResult second = seedUseCase.run(corpus);

        assertEquals(0, second.usersCreated());
        assertEquals(0, second.channelsCreated());
        assertEquals(0, second.membersAdded());
        assertEquals(0, second.messagesCreated());
        assertEquals(1, countMessagesInChannel(corpus.channels().get(0).name()));
    }

    @Test
    void seededUserCanLogInWithDefaultPassword() {
        SeedCorpus corpus = corpusFor("login");
        seedUseCase.run(corpus);

        String hash = jdbcClient.sql("SELECT password_hash FROM rw_users WHERE email = :email")
                .param("email", corpus.users().get(0).email())
                .query(String.class)
                .single();

        assertTrue(passwordEncoder.matches("Riwi123!", hash));
    }

    private long countUsersByEmail(String email) {
        return jdbcClient.sql("SELECT count(*) FROM rw_users WHERE email = :email")
                .param("email", email)
                .query(Long.class)
                .single();
    }

    private long countChannelsByName(String name) {
        return jdbcClient.sql("SELECT count(*) FROM rw_channels WHERE name = :name")
                .param("name", name)
                .query(Long.class)
                .single();
    }

    private long countMessagesInChannel(String channelName) {
        return jdbcClient.sql("""
                        SELECT count(*) FROM rw_messages m
                        JOIN rw_channels c ON c.id = m.channel_id
                        WHERE c.name = :name
                        """)
                .param("name", channelName)
                .query(Long.class)
                .single();
    }
}
