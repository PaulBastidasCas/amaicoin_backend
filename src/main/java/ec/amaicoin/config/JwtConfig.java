package ec.amaicoin.config;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.util.StringUtils;

/** Firma y comprueba el JWT de acceso con RS256. */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

    public static final String ISSUER = "amaicoin";
    public static final String AUDIENCE = "amaicoin-api";

    /** Dato del JWT con el rol. */
    public static final String ROLE = "role";

    /** Dato del JWT con la familia de la sesión: no cambia al renovar. */
    public static final String SESSION = "sid";

    private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);
    private static final int MIN_BITS = 2048;

    @Bean
    KeyPair jwtKeys(JwtProperties propiedades) {
        if (StringUtils.hasText(propiedades.privateKey()) && StringUtils.hasText(propiedades.publicKey())) {
            return leer(propiedades.privateKey(), propiedades.publicKey());
        }
        if (!propiedades.generateIfMissing()) {
            throw new IllegalStateException("Faltan JWT_PRIVATE_KEY y JWT_PUBLIC_KEY (el README dice cómo crearlas)");
        }
        log.warn("Sin claves para el JWT: se usan unas temporales, y al reiniciar habrá que renovar la sesión");
        return crear();
    }

    @Bean
    JwtEncoder jwtEncoder(KeyPair jwtKeys) {
        return NimbusJwtEncoder.withKeyPair((RSAPublicKey) jwtKeys.getPublic(), (RSAPrivateKey) jwtKeys.getPrivate()).build();
    }

    /** Además de la firma y el vencimiento, comprueba que el JWT sea de esta API. */
    @Bean
    JwtDecoder jwtDecoder(KeyPair jwtKeys) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) jwtKeys.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(List.of(
                new JwtClaimValidator<String>(JwtClaimNames.ISS, ISSUER::equals),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(AUDIENCE)))));
        return decoder;
    }

    private static KeyPair leer(String privada, String publica) {
        try {
            KeyFactory rsa = KeyFactory.getInstance("RSA");
            RSAPrivateKey firma = (RSAPrivateKey) rsa.generatePrivate(new PKCS8EncodedKeySpec(sinCabeceras(privada)));
            RSAPublicKey comprobacion = (RSAPublicKey) rsa.generatePublic(new X509EncodedKeySpec(sinCabeceras(publica)));
            if (!firma.getModulus().equals(comprobacion.getModulus())) {
                throw new IllegalStateException("JWT_PRIVATE_KEY y JWT_PUBLIC_KEY no son un par");
            }
            if (firma.getModulus().bitLength() < MIN_BITS) {
                throw new IllegalStateException("Las claves del JWT deben tener al menos " + MIN_BITS + " bits");
            }
            return new KeyPair(comprobacion, firma);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            // Sin la causa: su mensaje podría mostrar parte de la clave.
            throw new IllegalStateException("Las claves del JWT no son RSA en PEM (PKCS#8 la privada, X.509 la pública)");
        }
    }

    /** Un gestor de secretos puede guardar la clave en una sola línea o con los saltos escritos como \n. */
    private static byte[] sinCabeceras(String pem) {
        return Base64.getDecoder().decode(pem.replaceAll("-----[A-Z ]+-----", "").replace("\\n", "").replaceAll("\\s", ""));
    }

    private static KeyPair crear() {
        try {
            KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
            generador.initialize(MIN_BITS);
            return generador.generateKeyPair();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Esta JVM no tiene RSA", ex);
        }
    }
}
