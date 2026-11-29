package com.assurcy2000;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Point d'entrée de l'application Spring Boot.
 * <p>
 * Cette classe est dans le paquet racine {@code com.assurcy2000} : Spring cherche les
 * {@code @Controller}, {@code @Service}, les repositories et les entités dans ce paquet
 * et tous ses sous-paquets (model, service, controller, security…).
 * <p>
 * {@code @EnableScheduling} active les méthodes {@code @Scheduled} (expiration des contrats,
 * voir {@code ContractExpirationJob}).
 */
@SpringBootApplication
@EnableScheduling
public class AssurCy2000Application {

    public static void main(String[] args) {
        SpringApplication.run(AssurCy2000Application.class, args);
    }
}
