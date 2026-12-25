package com.xule.text2sql.conversation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * M3 in-memory conversation memory. Keeps the last few successful question/SQL
 * turns per conversationId so a follow-up question can reference prior context.
 * This is intentionally simple and not durable; a database-backed store can
 * replace it later without changing AskService.
 */
@Component
public class ConversationStore {

    private static final int MAX_TURNS = 5;

    private final Map<String, Deque<ConversationTurn>> turnsByConversation = new ConcurrentHashMap<>();

    public List<ConversationTurn> recent(String conversationId) {
        Deque<ConversationTurn> turns = turnsByConversation.get(conversationId);
        if (turns == null) {
            return List.of();
        }
        synchronized (turns) {
            return List.copyOf(turns);
        }
    }

    public void add(String conversationId, ConversationTurn turn) {
        Deque<ConversationTurn> turns = turnsByConversation.computeIfAbsent(
                conversationId, ignored -> new ArrayDeque<>());
        synchronized (turns) {
            turns.addLast(turn);
            while (turns.size() > MAX_TURNS) {
                turns.removeFirst();
            }
        }
    }
}
