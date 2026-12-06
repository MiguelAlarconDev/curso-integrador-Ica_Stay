package pe.edu.utp.icastay.ai;

import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {
    @Bean
    HttpClient ollamaHttpClient(AiProperties properties) {
        return HttpClient.newBuilder().connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Bean
    AiProvider aiProvider(AiProperties properties, ObjectMapper mapper,
            @org.springframework.beans.factory.annotation.Qualifier("ollamaHttpClient") HttpClient client,
            @org.springframework.beans.factory.annotation.Value("${icastay.ai.provider:ollama}") String provider,
            @org.springframework.beans.factory.annotation.Value("${icastay.ai.groq-api-key:}") String key,
            @org.springframework.beans.factory.annotation.Value("${icastay.ai.groq-model:}") String model,
            @org.springframework.beans.factory.annotation.Value("${icastay.ai.tools-enabled:true}") boolean tools) {
        var selected = switch (provider) {
            case "ollama" -> new OllamaClient(client, mapper, properties);
            case "groq" -> new GroqClient(client, mapper, properties, key, model, tools);
            default -> throw new IllegalArgumentException("Proveedor de IA inválido");
        };
        TourismKnowledge.shared(); // Validate the bundled corpus before serving requests.
        org.slf4j.LoggerFactory.getLogger(AiConfiguration.class).info("AI_CONFIG provider={} model={} maxOutputTokens={} tools={}",
                provider, AbstractAiClient.safeModel(selected.model()), properties.maxTokens(), selected.supportsTools());
        return selected;
    }
}
