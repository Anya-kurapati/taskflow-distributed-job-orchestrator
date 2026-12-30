package com.taskflow.job.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "taskflow.jwt")
public class JwtKeyProperties {

    private String privateKeyFile;
    private String publicKeyFile;

    public String getPrivateKeyFile() { return privateKeyFile; }
    public void setPrivateKeyFile(String privateKeyFile) { this.privateKeyFile = privateKeyFile; }
    public String getPublicKeyFile() { return publicKeyFile; }
    public void setPublicKeyFile(String publicKeyFile) { this.publicKeyFile = publicKeyFile; }
}
