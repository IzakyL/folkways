package io.github.izakyl.folkways.assistant.client;

import io.github.izakyl.folkways.assistant.tool.ConfirmedAction;
import io.github.izakyl.jpi.agent.AgentTool;
import io.github.izakyl.jpi.ai.AiProvider;
import io.github.izakyl.jpi.ai.ApiKeyResolver;
import io.github.izakyl.jpi.ai.AnthropicMessages;
import io.github.izakyl.jpi.ai.GoogleGenerativeAi;
import io.github.izakyl.jpi.ai.Model;
import io.github.izakyl.jpi.ai.StreamOptions;
import io.github.izakyl.jpi.mc.JpiMini;
import io.github.izakyl.jpi.profile.Profile;
import java.util.List;

// Provider choices come from jpi-mini's profiles; the assistant sets its own budgets, timeouts and retries.
final class AssistantModels {

    record Runtime(Model model, StreamOptions options, AiProvider provider) {
    }

    private AssistantModels() {
    }

    static List<AgentTool> tools(boolean privileged, ConfirmedAction.Transport transport,
            ConfirmedAction.Confirmation confirmation, ConfirmedAction.Capture capture) {
        return List.of(new ConfirmedAction(privileged, transport, confirmation, capture));
    }

    static Runtime create(AssistantSettings settings) {
        // Overrides without a saved entry build an unsaved profile that has no key.
        Profile profile = new Profile(settings.id() == null ? "unsaved" : settings.id(), settings.provider(),
                settings.api(), "", settings.baseUrl(), settings.model(), settings.imageInput());
        Model model = profile.toModel();
        int maxTokens = switch (profile.api()) {
            // The cap covers reasoning as well as the answer, so long working-out must not cut off the turn.
            case "openai-completions" -> Profile.DEEPSEEK.equals(profile.provider()) ? 32768 : 1024;
            case AnthropicMessages.API, GoogleGenerativeAi.API -> model.maxTokens();
            default -> 1024;
        };
        StreamOptions options = profile.streamOptions(keyResolver(settings)).maxTokens(maxTokens).maxRetries(2)
                .requestTimeoutMs(60000).idleTimeoutMs(60000).build();
        return new Runtime(model, options, JpiMini.providers());
    }

    private static ApiKeyResolver keyResolver(AssistantSettings settings) {
        String id = settings.id();
        return model -> id == null ? null : JpiMini.profiles().apiKey(id).orElse(null);
    }
}
