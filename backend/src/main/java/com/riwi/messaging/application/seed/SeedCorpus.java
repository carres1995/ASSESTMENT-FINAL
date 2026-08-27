package com.riwi.messaging.application.seed;

import java.util.List;

public record SeedCorpus(List<SeedUser> users, List<SeedChannel> channels, List<SeedMessage> messages) {

    public record SeedUser(String email, String fullName, String position) {
    }

    public record SeedChannel(String name, String type, List<String> members) {
    }

    public record SeedMessage(String channel, String sender, String content) {
    }
}
