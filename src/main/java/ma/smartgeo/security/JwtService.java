package ma.smartgeo.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * Fabrique et vérifie les jetons JWT de l'appli Android.
 */
@Service
public class JwtService {

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(@Value("${smartgeo.jwt.secret}") String secret,
                      @Value("${smartgeo.jwt.expiration-hours}") long expirationHours) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.expirationMs = expirationHours * 60 * 60 * 1000;
    }

    /** Crée un jeton pour cet utilisateur (valable 24 h). */
    public String generateToken(String username, String role) {
        Date now = new Date();
        return Jwts.builder()
                .subject(username)                                   // à qui appartient le badge
                .claim("role", role)                                 // son rôle (USER / ADMIN)
                .issuedAt(now)                                       // date de création
                .expiration(new Date(now.getTime() + expirationMs))  // date d'expiration
                .signWith(key)                                       // signature avec la clé secrète
                .compact();
    }

    /**
     * Vérifie le jeton et renvoie l'identifiant de son propriétaire.
     * Lance une erreur si le jeton est faux, modifié ou expiré.
     */
    public String extractUsername(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }
}