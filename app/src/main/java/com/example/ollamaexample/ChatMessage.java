package com.example.ollamaexample;

public final class ChatMessage {
    final String role;
    final String content;
    final String thinking;

    ChatMessage(String role, String content) {
        this(role, content, "");
    }

    ChatMessage(String role, String content, String thinking) {
        this.role = role;
        this.content = content;
        this.thinking = thinking != null ? thinking : "";
    }
}
