package com.example.ollamaexample;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

final class ChatHistoryManager {
    private final ChatHistoryRepository repository;
    private final String newChatTitle;
    private final ArrayList<ChatSession> sessions = new ArrayList<>();
    private String currentChatId;
    /** Prompt that new chats start with (the one set in Settings). */
    private String defaultSystemPrompt;

    ChatHistoryManager(ChatHistoryRepository repository, String newChatTitle,
                       String defaultSystemPrompt) throws JSONException {
        this.repository = repository;
        this.newChatTitle = newChatTitle;
        this.defaultSystemPrompt = defaultSystemPrompt;
        sessions.addAll(repository.load(defaultSystemPrompt));
        currentChatId = repository.loadCurrentChatId();
        if (getCurrentChat() == null) {
            if (sessions.isEmpty()) {
                sessions.add(createSession());
            }
            currentChatId = sessions.get(0).id;
            save();
        }
    }

    List<ChatSession> getSessions() {
        return Collections.unmodifiableList(sessions);
    }

    ChatSession getCurrentChat() {
        for (ChatSession session : sessions) {
            if (session.id.equals(currentChatId)) {
                return session;
            }
        }
        return null;
    }

    void createChat() throws JSONException {
        ChatSession session = createSession();
        sessions.add(0, session);
        currentChatId = session.id;
        save();
    }

    void selectChat(String chatId) throws JSONException {
        for (ChatSession session : sessions) {
            if (session.id.equals(chatId)) {
                currentChatId = chatId;
                save();
                return;
            }
        }
        throw new IllegalArgumentException("Unknown chat: " + chatId);
    }

    void addMessage(ChatSession session, String role, String content) throws JSONException {
        addMessage(session, role, content, "");
    }

    void addMessage(ChatSession session, String role, String content, String thinking) throws JSONException {
        if (!sessions.contains(session)) {
            throw new IllegalArgumentException("Chat does not belong to this history");
        }
        if (session.messages.isEmpty() && "user".equals(role)) {
            session.title = content.length() > 42
                    ? content.substring(0, 42).trim() + "..."
                    : content;
        }
        session.messages.add(new ChatMessage(role, content, thinking));
        save();
    }

    /** Changes how the AI behaves in this one chat (future messages only). */
    void setSystemPrompt(ChatSession session, String systemPrompt) throws JSONException {
        if (!sessions.contains(session)) {
            throw new IllegalArgumentException("Chat does not belong to this history");
        }
        session.systemPrompt = systemPrompt;
        save();
    }

    String getDefaultSystemPrompt() {
        return defaultSystemPrompt;
    }

    /** Only affects chats created from now on. */
    void setDefaultSystemPrompt(String defaultSystemPrompt) {
        this.defaultSystemPrompt = defaultSystemPrompt;
    }

    private ChatSession createSession() {
        return new ChatSession(UUID.randomUUID().toString(), newChatTitle, defaultSystemPrompt);
    }

    private void save() throws JSONException {
        repository.save(sessions, currentChatId);
    }
}
