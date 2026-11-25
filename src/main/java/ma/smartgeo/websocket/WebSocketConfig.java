package ma.smartgeo.websocket;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Temps réel : le serveur pousse les nouvelles positions, messages et demandes
 * vers les pages web de l'admin (carte, messagerie, demandes).
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // L'adresse où les pages web se connectent : /ws
        // SockJS = plan B si le navigateur ne supporte pas les WebSockets
        registry.addEndpoint("/ws").withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // Les "chaînes" auxquelles les pages s'abonnent : /topic/positions, /topic/messages/1...
        registry.enableSimpleBroker("/topic");
        // Préfixe des messages envoyés PAR les pages vers le serveur (on n'en a pas besoin pour l'instant)
        registry.setApplicationDestinationPrefixes("/app");
    }
}