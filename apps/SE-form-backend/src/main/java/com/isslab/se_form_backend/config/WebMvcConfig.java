package com.isslab.se_form_backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Only the actual SPA routes forward to index.html. Unknown APIs/assets retain their errors. */
@Configuration(proxyBeanMethods = false)
public class WebMvcConfig implements WebMvcConfigurer {
    @Override public void addViewControllers(ViewControllerRegistry registry) {
        for (String route : new String[]{"/", "/form", "/form/", "/user/password/change", "/user/password/reset"}) {
            registry.addViewController(route).setViewName("forward:/index.html");
        }
    }
}
