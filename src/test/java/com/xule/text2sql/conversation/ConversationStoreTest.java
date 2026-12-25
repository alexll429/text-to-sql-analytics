package com.xule.text2sql.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ConversationStoreTest {

    @Test
    void keepsOnlyRecentTurnsAndIsolatesConversations() {
        ConversationStore store = new ConversationStore();
        for (int i = 1; i <= 7; i++) {
            store.add("conv-a", new ConversationTurn("q" + i, "SELECT " + i));
        }
        store.add("conv-b", new ConversationTurn("other", "SELECT 99"));

        assertThat(store.recent("conv-a")).extracting(ConversationTurn::question)
                .containsExactly("q3", "q4", "q5", "q6", "q7");
        assertThat(store.recent("conv-b")).hasSize(1);
        assertThat(store.recent("unknown")).isEmpty();
    }
}
