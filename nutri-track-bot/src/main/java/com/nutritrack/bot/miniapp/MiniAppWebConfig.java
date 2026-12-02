package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.telegram.BotProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Serves the Mini App SPA from {@code classpath:/static/app/} under {@code /app/} (hashed assets cached for a
 * year, {@code index.html} never cached) and guards {@code /api/miniapp/**} with {@link MiniAppAuthInterceptor}.
 * Controllers receive the validated user as an {@link InitDataValidator.WebAppUser} parameter.
 */
@Configuration(proxyBeanMethods = false)
public class MiniAppWebConfig implements WebMvcConfigurer {

    public static final String API = "/api/miniapp";

    private final InitDataValidator validator;

    public MiniAppWebConfig(InitDataValidator validator) {
        this.validator = validator;
    }

    @Configuration(proxyBeanMethods = false)
    static class ValidatorConfig {
        @Bean
        InitDataValidator initDataValidator(BotProperties bot, MiniAppProperties properties, Clock clock) {
            return new InitDataValidator(bot.token(), properties.authMaxAge(), clock);
        }
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new MiniAppAuthInterceptor(validator)).addPathPatterns(API + "/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return parameter.getParameterType() == InitDataValidator.WebAppUser.class;
            }

            @Override
            public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest request,
                                          WebDataBinderFactory binderFactory) {
                Object user = request.getAttribute(MiniAppAuthInterceptor.USER_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
                if (user == null) {
                    throw new IllegalStateException("Mini App user missing: handler outside " + API);
                }
                return user;
            }
        });
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController("/app", "/app/");
        registry.addViewController("/app/").setViewName("forward:/app/index.html");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/app/assets/**")
                .addResourceLocations("classpath:/static/app/assets/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
        // Top-level files of the SPA (index.html): revalidated on every load, so a new build is picked up.
        registry.addResourceHandler("/app/*")
                .addResourceLocations("classpath:/static/app/")
                .setCacheControl(CacheControl.noCache());
    }
}
