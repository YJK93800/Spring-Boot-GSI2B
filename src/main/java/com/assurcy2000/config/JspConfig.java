package com.assurcy2000.config;

import org.apache.tomcat.util.descriptor.web.JspConfigDescriptorImpl;
import org.apache.tomcat.util.descriptor.web.JspPropertyGroup;
import org.apache.tomcat.util.descriptor.web.JspPropertyGroupDescriptorImpl;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Toutes les vues ({@code .jsp}) et leurs fragments inclus ({@code .jspf}) sont lus en UTF-8.
 * <p>
 * Remplace le {@code <jsp-config>} de l'ancien {@code web.xml}, que le Tomcat embarqué de Spring Boot
 * ne lit pas. Sans ce réglage, Tomcat lit les {@code .jspf} en ISO-8859-1 :
 * « Déclaré » s'affiche « DÃ©clarÃ© ».
 */
@Configuration
public class JspConfig {

    /**
     * Appelé par Spring Boot avant le démarrage du Tomcat embarqué : ajoute l'équivalent de
     * <pre>
     * &lt;jsp-property-group&gt;
     *     &lt;url-pattern&gt;*.jsp&lt;/url-pattern&gt;
     *     &lt;url-pattern&gt;*.jspf&lt;/url-pattern&gt;
     *     &lt;page-encoding&gt;UTF-8&lt;/page-encoding&gt;
     * &lt;/jsp-property-group&gt;
     * </pre>
     *
     * @return la personnalisation du serveur Tomcat
     */
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> jspUtf8() {
        return factory -> factory.addContextCustomizers(context -> {
            JspPropertyGroup group = new JspPropertyGroup();
            group.addUrlPattern("*.jsp");
            group.addUrlPattern("*.jspf");
            group.setPageEncoding("UTF-8");
            context.setJspConfigDescriptor(new JspConfigDescriptorImpl(
                    List.of(new JspPropertyGroupDescriptorImpl(group)), List.of()));
        });
    }
}
