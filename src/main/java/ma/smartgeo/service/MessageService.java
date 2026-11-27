package ma.smartgeo.service;

import ma.smartgeo.api.dto.ConversationResponse;
import ma.smartgeo.api.dto.MessageResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.entity.Message;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.repository.MessageRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Messaging between the admin (web) and the users (Android app).
 * The admin talks with any user; a user only talks with the admin.
 */
@Service
public class MessageService {

    private static final int MAX_LENGTH = 2000;

    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final FileStorageService fileStorageService;

    public MessageService(MessageRepository messageRepository,
                          UserRepository userRepository,
                          AccountRepository accountRepository,
                          FileStorageService fileStorageService) {
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.fileStorageService = fileStorageService;
    }

    /** Web admin: one line per user (active users, or anyone who already has messages). */
    @Transactional(readOnly = true)
    public List<ConversationResponse> conversations(Account current) {
        Admin admin = requireAdmin(current);
        List<ConversationResponse> result = new ArrayList<>();
        for (User user : userRepository.findAllByOrderByNameAsc()) {
            List<Message> thread = messageRepository.findConversation(admin.getId(), user.getId());
            if (thread.isEmpty() && user.getStatus() != AccountStatus.ACTIVE) {
                continue;
            }
            Message last = thread.isEmpty() ? null : thread.get(thread.size() - 1);
            long unread = messageRepository.countBySenderIdAndReceiverIdAndReadAtIsNull(user.getId(), admin.getId());
            result.add(new ConversationResponse(
                    user.getId(),
                    user.getName(),
                    last == null ? "" : preview(last),
                    last == null ? null : last.getSentAt(),
                    unread));
        }
        return result;
    }

    /** Admin: messages with userId. User (app): their messages with the admin (userId ignored). */
    @Transactional(readOnly = true)
    public List<MessageResponse> thread(Account current, Long userId) {
        Long otherId = current instanceof Admin ? requireUserId(userId) : mainAdmin().getId();
        return messageRepository.findConversation(current.getId(), otherId).stream()
                .map(MessageResponse::from)
                .toList();
    }

    @Transactional
    public MessageResponse send(Account current, Long receiverId, String content, MultipartFile file) {
        String text = content == null ? "" : content.trim();
        boolean hasFile = file != null && !file.isEmpty();
        if (text.isEmpty() && !hasFile) {
            throw new IllegalArgumentException("Le message est vide.");
        }
        if (text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Le message ne doit pas dépasser 2000 caractères.");
        }
        Account receiver = current instanceof Admin
                ? userRepository.findById(requireUserId(receiverId))
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."))
                : mainAdmin();

        Message message = new Message();
        message.setSender(current);
        message.setReceiver(receiver);
        message.setContent(text.isEmpty() ? null : text);
        if (hasFile) {
            message.setFileUrl(fileStorageService.store(file));
        }
        return MessageResponse.from(messageRepository.save(message));
    }

    /** Admin: mark as read what userId sent. User: mark as read what the admin sent. */
    @Transactional
    public void markAsRead(Account current, Long userId) {
        if (current instanceof Admin) {
            messageRepository.markAsRead(requireUserId(userId), current.getId(), Instant.now());
        } else {
            messageRepository.markAsRead(mainAdmin().getId(), current.getId(), Instant.now());
        }
    }

    private Admin requireAdmin(Account account) {
        if (account instanceof Admin admin) {
            return admin;
        }
        throw new AccessDeniedException("Réservé à l'administrateur.");
    }

    private Long requireUserId(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Le paramètre userId est obligatoire.");
        }
        return userId;
    }

    /** The admin account the app users talk to (the first one, id 1). */
    private Admin mainAdmin() {
        return accountRepository.findAll().stream()
                .filter(Admin.class::isInstance)
                .map(Admin.class::cast)
                .min(Comparator.comparing(Account::getId))
                .orElseThrow(() -> new NoSuchElementException("Aucun administrateur."));
    }

    private static String preview(Message m) {
        if (m.getContent() != null && !m.getContent().isBlank()) {
            return m.getContent();
        }
        return "Pièce jointe : " + MessageResponse.fileNameOf(m.getFileUrl());
    }
}