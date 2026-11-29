package com.assurcy2000;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;

/**
 * Permet aussi de déployer le .war dans un Tomcat externe.
 * Inutile avec {@code ./mvnw spring-boot:run} (Tomcat embarqué), mais généré par Spring Initializr.
 */
public class ServletInitializer extends SpringBootServletInitializer {

    @Override
    protected SpringApplicationBuilder configure(SpringApplicationBuilder application) {
        return application.sources(AssurCy2000Application.class);
    }
}
