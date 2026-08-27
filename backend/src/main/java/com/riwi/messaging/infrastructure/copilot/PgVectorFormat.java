package com.riwi.messaging.infrastructure.copilot;

import java.util.List;

/**
 * pgvector accepts a bracketed literal ("[0.1,0.2,...]") cast with ::vector;
 * binding it as a plain JDBC varchar parameter works because pgvector
 * declares an explicit varchar-to-vector cast.
 */
public final class PgVectorFormat {

    private PgVectorFormat() {
    }

    public static String toLiteral(List<Float> embedding) {
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < embedding.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(embedding.get(i));
        }
        return builder.append(']').toString();
    }
}
