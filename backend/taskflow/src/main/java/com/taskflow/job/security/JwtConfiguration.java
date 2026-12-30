package com.taskflow.job.security;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
@EnableConfigurationProperties(JwtKeyProperties.class)
public class JwtConfiguration {

    @Bean
    @Profile({"local", "test"})
    KeyPair localJwtKeyPair() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    @Bean
    @Profile("prod")
    KeyPair productionJwtKeyPair(JwtKeyProperties properties) throws Exception {
        var keyFactory = KeyFactory.getInstance("RSA");
        var privatePem = Files.readString(Path.of(properties.getPrivateKeyFile()));
        var publicPem = Files.readString(Path.of(properties.getPublicKeyFile()));
        var privateBytes = decodePem(privatePem, "PRIVATE KEY");
        var publicBytes = decodePem(publicPem, "PUBLIC KEY");
        var privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(privateBytes));
        var publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(publicBytes));
        return new KeyPair(publicKey, privateKey);
    }

    @Bean
    JwtEncoder jwtEncoder(KeyPair keyPair) {
        var rsaJwk = new RSAKey.Builder((java.security.interfaces.RSAPublicKey) keyPair.getPublic())
                .privateKey((java.security.interfaces.RSAPrivateKey) keyPair.getPrivate())
                .keyID("taskflow-rsa")
                .build();
        var jwkSource = new ImmutableJWKSet<SecurityContext>(new JWKSet(rsaJwk));
        return new NimbusJwtEncoder(jwkSource);
    }

    @Bean
    JwtDecoder jwtDecoder(KeyPair keyPair) {
        var decoder = NimbusJwtDecoder.withPublicKey((java.security.interfaces.RSAPublicKey) keyPair.getPublic()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("taskflow"));
        return decoder;
    }

    private byte[] decodePem(String pem, String label) {
        var stripped = pem.replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "");
        return Base64.getMimeDecoder().decode(stripped);
    }
}
