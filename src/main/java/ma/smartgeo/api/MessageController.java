package ma.smartgeo.api;

import ma.smartgeo.api.dto.ConversationResponse;
import ma.smartgeo.api.dto.MessageResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.FileStorageService;
import ma.smartgeo.service.MessageService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Principal;
import java.util.List;

/** Messaging: web admin (session) and Android app (JWT). */
@RestController
@RequestMapping("/api")
public class MessageController {

    private final MessageService messageService;
    private final FileStorageService fileStorageService;
    private final AccountRepository accountRepository;

    public MessageController(MessageService messageService,
                             FileStorageService fileStorageService,
                             AccountRepository accountRepository) {
        this.messageService = messageService;
        this.fileStorageService = fileStorageService;
        this.accountRepository = accountRepository;
    }

    /** Web admin: the conversation list. */
    @GetMapping("/conversations")
    public List<ConversationResponse> conversations(Principal principal) {
        return messageService.conversations(current(principal));
    }

    /** Admin: ?userId=… required. App: no parameter needed. */
    @GetMapping("/messages")
    public List<MessageResponse> thread(@RequestParam(required = false) Long userId, Principal principal) {
        return messageService.thread(current(principal), userId);
    }

    /** Send a message (form-data: receiverId, content, file — all optional except text or file). */
    @PostMapping(value = "/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MessageResponse> send(@RequestParam(required = false) Long receiverId,
                                                @RequestParam(required = false) String content,
                                                @RequestParam(required = false) MultipartFile file,
                                                Principal principal) {
        MessageResponse sent = messageService.send(current(principal), receiverId, content, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(sent);
    }

    /** Opening a conversation = reading it. */
    @PutMapping("/messages/read")
    public ResponseEntity<Void> markAsRead(@RequestParam(required = false) Long userId, Principal principal) {
        messageService.markAsRead(current(principal), userId);
        return ResponseEntity.noContent().build();
    }

    /** Download / show an attachment (any logged-in account). */
    @GetMapping("/files/{folder}/{name}")
    public ResponseEntity<Resource> file(@PathVariable String folder, @PathVariable String name) throws IOException {
        Path path = fileStorageService.load(folder, name);
        String type = audioType(name);
        if (type == null) type = Files.probeContentType(path);
        return ResponseEntity.ok()
                .contentType(type == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(type))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + name + "\"")
                .body(new FileSystemResource(path));
    }

    /** Voice messages: Windows doesn't always know these types, so we say them ourselves. */
    private static String audioType(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".m4a")) return "audio/mp4";
        if (lower.endsWith(".aac")) return "audio/aac";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".webm")) return "audio/webm";
        return null;
    }

    private Account current(Principal principal) {
        return accountRepository.findByUsername(principal.getName()).orElseThrow();
    }
}