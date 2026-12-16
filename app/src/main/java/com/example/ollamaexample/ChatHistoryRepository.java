package com.example.ollamaexample;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class ChatHistoryRepository {
    private final SharedPreferences preferences;
    private final String historyKey;
    private final String currentChatKey;

    ChatHistoryRepository(SharedPreferences preferences, String historyKey, String currentChatKey) {
        this.preferences = preferences;
        this.historyKey = historyKey;
        this.currentChatKey = currentChatKey;
    }

    /** Chats saved before per-chat prompts existed get {@code defaultSystemPrompt}. */
    List<ChatSession> load(String defaultSystemPrompt) throws JSONException {
        ArrayList<ChatSession> sessions = new ArrayList<>();
        String saved = preferences.getString(historyKey, null);
        if (saved == null) {
            return sessions;
        }

        JSONArray jsonSessions = new JSONArray(saved);
        for (int i = 0; i < jsonSessions.length(); i++) {
            JSONObject item = jsonSessions.getJSONObject(i);
            ChatSession session = new ChatSession(item.getString("id"), item.getString("title"),
                    item.has("systemPrompt") ? item.getString("systemPrompt") : defaultSystemPrompt);
            JSONArray jsonMessages = item.getJSONArray("messages");
            for (int j = 0; j < jsonMessages.length(); j++) {
                JSONObject message = jsonMessages.getJSONObject(j);
                session.messages.add(new ChatMessage(
                        message.getString("role"),
                        message.getString("content"),
                        message.optString("thinking", "")));
            }
            sessions.add(session);
        }
        return sessions;
    }

    String loadCurrentChatId() {
        return preferences.getString(currentChatKey, null);
    }

    void save(List<ChatSession> sessions, String currentChatId) throws JSONException {
        JSONArray jsonSessions = new JSONArray();
        for (ChatSession session : sessions) {
            JSONObject item = new JSONObject();
            item.put("id", session.id);
            item.put("title", session.title);
            item.put("systemPrompt", session.systemPrompt);
            JSONArray jsonMessages = new JSONArray();
            for (ChatMessage message : session.messages) {
                JSONObject jsonMessage = new JSONObject();
                jsonMessage.put("role", message.role);
                jsonMessage.put("content", message.content);
                if (!message.thinking.isEmpty()) {
                    jsonMessage.put("thinking", message.thinking);
                }
                jsonMessages.put(jsonMessage);
            }
            item.put("messages", jsonMessages);
            jsonSessions.put(item);
        }
        preferences.edit()
                .putString(historyKey, jsonSessions.toString())
                .putString(currentChatKey, currentChatId)
                .apply();
    }
}
