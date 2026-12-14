package com.example.ollamaexample;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.ollama4school.Ollama4School;
import com.ollama4school.OllamaOkHttpClient;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends AppCompatActivity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile Ollama4School ai;
    private volatile boolean destroyed;

    private TextView status;
    private EditText input;
    private EditText systemPromptInput;
    private LinearLayout messages;
    private ScrollView chatScroll;
    private MaterialButton chatTab;
    private MaterialButton settingsTab;
    private View chatContent;
    private View settingsContent;
    private MaterialButton sendButton;
    private MaterialButton stopButton;
    private MaterialButton newChatButton;
    private MaterialButton saveSettingsButton;

    private boolean busy;
    private boolean streaming;
    private boolean connectionAttemptInProgress;
    private volatile boolean stopRequested;
    private String connectedStatus;
    private volatile String systemPrompt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    Math.max(systemBars.bottom, ime.bottom));
            return insets;
        });

        status = findViewById(R.id.status);
        input = findViewById(R.id.input);
        systemPromptInput = findViewById(R.id.system_prompt);
        messages = findViewById(R.id.messages);
        chatScroll = findViewById(R.id.chat_scroll);
        chatTab = findViewById(R.id.chat_tab);
        settingsTab = findViewById(R.id.settings_tab);
        chatContent = findViewById(R.id.chat_content);
        settingsContent = findViewById(R.id.settings_content);
        sendButton = findViewById(R.id.send);
        stopButton = findViewById(R.id.stop);
        newChatButton = findViewById(R.id.new_chat);
        saveSettingsButton = findViewById(R.id.save_settings);

        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        systemPrompt = preferences.getString(
                getString(R.string.system_prompt_preference), getString(R.string.default_system_prompt));
        systemPromptInput.setText(systemPrompt);
        chatTab.setOnClickListener(view -> showTab(true));
        settingsTab.setOnClickListener(view -> showTab(false));
        saveSettingsButton.setOnClickListener(view -> saveSettings());
        showTab(true);
        sendButton.setOnClickListener(view -> sendQuestion());
        stopButton.setOnClickListener(view -> stopResponse());
        newChatButton.setOnClickListener(view -> startNewChat());
        input.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendQuestion();
                return true;
            }
            return false;
        });

        status.setText(R.string.status_connecting);
        connect();
    }

    private void connect() {
        if (connectionAttemptInProgress || destroyed) {
            return;
        }

        connectionAttemptInProgress = true;
        status.setText(R.string.status_connecting);
        status.setOnClickListener(null);

        io.execute(() -> {
            try {
                Ollama4School client = Ollama4School.connect(this);
                client.setSystemPrompt(systemPrompt);
                if (destroyed) {
                    client.cancel();
                    return;
                }

                ai = client;
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    connectedStatus = getString(R.string.status_connected, client.getServers().size());
                    status.setText(connectedStatus);
                    connectionAttemptInProgress = false;
                    updateControls();
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    connectionAttemptInProgress = false;
                    status.setText(getString(R.string.status_connection_failed, e.getMessage()));
                    status.setOnClickListener(view -> connect());
                    status.setClickable(true);
                });
            }
        });
    }

    private void sendQuestion() {
        String question = input.getText().toString().trim();
        Ollama4School client = ai;
        if (question.isEmpty() || client == null || busy) {
            return;
        }

        input.setText("");
        addMessage(getString(R.string.role_you), question, true);
        TextView answer = addMessage(getString(R.string.role_ai), "", false);
        AtomicBoolean firstToken = new AtomicBoolean(true);
        stopRequested = false;
        busy = true;
        streaming = true;
        status.setText(R.string.status_thinking);
        updateControls();

        io.execute(() -> {
            try {
                client.askStream(question, new OllamaOkHttpClient.StreamListener() {
                    @Override
                    public void onContent(String token) {
                        runOnUiThread(() -> {
                            if (destroyed) {
                                return;
                            }
                            boolean followLatest = isNearBottom();
                            if (firstToken.getAndSet(false)) {
                                answer.setText(token);
                            } else {
                                answer.append(token);
                            }
                            if (followLatest) {
                                scrollToLatest();
                            }
                        });
                    }

                    @Override
                    public void onThinking(String token) {
                        runOnUiThread(() -> {
                            if (!destroyed) {
                                status.setText(R.string.status_thinking);
                            }
                        });
                    }
                });
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    status.setText(R.string.status_ready);
                    finishRequest();
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    String message = stopRequested
                            ? getString(R.string.response_stopped)
                            : getString(R.string.response_failed, e.getMessage());
                    if (firstToken.get()) {
                        answer.setText(message);
                    } else {
                        answer.append("\n\n" + message);
                    }
                    status.setText(R.string.status_ready);
                    finishRequest();
                    scrollToLatest();
                });
            }
        });
    }

    private void stopResponse() {
        Ollama4School client = ai;
        if (!streaming || client == null) {
            return;
        }
        stopRequested = true;
        status.setText(R.string.status_stopping);
        client.cancel();
    }

    private void startNewChat() {
        Ollama4School client = ai;
        if (client == null || busy) {
            return;
        }

        busy = true;
        status.setText(R.string.status_resetting);
        updateControls();
        io.execute(() -> {
            client.reset();
            runOnUiThread(() -> {
                if (destroyed) {
                    return;
                }
                messages.removeAllViews();
                busy = false;
                status.setText(connectedStatus);
                updateControls();
            });
        });
    }

    private void showTab(boolean showChat) {
        chatContent.setVisibility(showChat ? View.VISIBLE : View.GONE);
        settingsContent.setVisibility(showChat ? View.GONE : View.VISIBLE);
        chatTab.setSelected(showChat);
        settingsTab.setSelected(!showChat);
        chatTab.setBackgroundTintList(ColorStateList.valueOf(showChat ? 0xFF31558E : 0xFFE8ECF4));
        settingsTab.setBackgroundTintList(ColorStateList.valueOf(showChat ? 0xFFE8ECF4 : 0xFF31558E));
        chatTab.setTextColor(showChat ? 0xFFFFFFFF : 0xFF31558E);
        settingsTab.setTextColor(showChat ? 0xFF31558E : 0xFFFFFFFF);
    }

    private void saveSettings() {
        systemPrompt = systemPromptInput.getText().toString().trim();
        getPreferences(MODE_PRIVATE).edit()
                .putString(getString(R.string.system_prompt_preference), systemPrompt)
                .apply();
        Ollama4School client = ai;
        if (client != null) {
            client.setSystemPrompt(systemPrompt);
        }
        showTab(true);
    }

    private TextView addMessage(String role, String text, boolean fromUser) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(fromUser ? Gravity.END : Gravity.START);
        row.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(11));
        bubble.setBackground(createBubbleBackground(fromUser ? 0xFFDCE8FF : 0xFFFFFFFF));
        bubble.setElevation(dp(1));

        TextView roleView = new TextView(this);
        roleView.setText(role);
        roleView.setTextColor(fromUser ? 0xFF31558E : 0xFF57637A);
        roleView.setTextSize(12);
        roleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        roleView.setMaxWidth(getResources().getDisplayMetrics().widthPixels * 4 / 5 - dp(28));
        bubble.addView(roleView);

        TextView body = new TextView(this);
        body.setText(text);
        body.setTextColor(0xFF17213A);
        body.setTextSize(16);
        body.setLineSpacing(dp(2), 1.0f);
        body.setTextIsSelectable(true);
        body.setMaxWidth(getResources().getDisplayMetrics().widthPixels * 4 / 5 - dp(28));
        bubble.addView(body);

        row.addView(bubble, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(12);
        messages.addView(row, rowParams);
        scrollToLatest();
        return body;
    }

    private GradientDrawable createBubbleBackground(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(18));
        return background;
    }

    private void updateControls() {
        sendButton.setEnabled(ai != null && !busy);
        newChatButton.setEnabled(ai != null && !busy);
        saveSettingsButton.setEnabled(!busy);
        sendButton.setVisibility(streaming ? View.GONE : View.VISIBLE);
        stopButton.setVisibility(streaming ? View.VISIBLE : View.GONE);
    }

    private void finishRequest() {
        busy = false;
        streaming = false;
        updateControls();
    }

    private void scrollToLatest() {
        chatScroll.post(() -> chatScroll.scrollTo(0, chatScroll.getChildAt(0).getHeight()));
    }

    private boolean isNearBottom() {
        View content = chatScroll.getChildAt(0);
        if (content == null) {
            return true;
        }
        int remaining = content.getHeight() - chatScroll.getScrollY() - chatScroll.getHeight();
        return remaining <= dp(48);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        Ollama4School client = ai;
        if (client != null) {
            client.cancel();
        }
        io.shutdownNow();
        super.onDestroy();
    }
}
