package io.yak.ops.api.configuration;

import io.yak.ops.api.controller.dataservice.DataServiceVisibilityInterceptor;
import io.yak.ops.api.controller.modeling.ModelingProjectAccessInterceptor;
import io.yak.ops.api.filter.SpaFallbackFilter;
import io.yak.ops.api.interceptor.LocaleChangeInterceptor;
import io.yak.ops.api.interceptor.LoginHandlerInterceptor;
import io.yak.ops.api.interceptor.RateLimitInterceptor;

import java.util.Locale;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;

/**
 * application configuration
 */
@Configuration
public class AppConfiguration implements WebMvcConfigurer {

    public static final String LOGIN_INTERCEPTOR_PATH_PATTERN = "/**/*";
    public static final String LOGIN_PATH_PATTERN = "/login/**";
    public static final String REGISTER_PATH_PATTERN = "/users/register";
    public static final String PATH_PATTERN = "/**";
    public static final String DATA_SERVICE_RUNTIME_PATH_PATTERN = "/api/v1/data-service/runtime/**";
    public static final String LOCALE_LANGUAGE_COOKIE = "language";

    @Autowired
    private ApiConfig apiConfig;

    @Autowired
    private ModelingProjectAccessInterceptor modelingProjectAccessInterceptor;

    @Autowired
    private DataServiceVisibilityInterceptor dataServiceVisibilityInterceptor;

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.addAllowedOrigin("*");
        config.addAllowedMethod("*");
        config.addAllowedHeader("*");
        UrlBasedCorsConfigurationSource configSource = new UrlBasedCorsConfigurationSource();
        configSource.registerCorsConfiguration(PATH_PATTERN, config);
        return new CorsFilter(configSource);
    }

    @Bean
    public LoginHandlerInterceptor loginInterceptor() {
        return new LoginHandlerInterceptor();
    }

    /**
     * Forward browser navigations to the React entry point without intercepting API requests.
     * The Accept header keeps GET /resources API calls separate from the /resources UI route.
     */
    @Bean
    public FilterRegistrationBean<SpaFallbackFilter> spaFallbackFilter() {
        FilterRegistrationBean<SpaFallbackFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new SpaFallbackFilter());
        registration.setName("spaFallbackFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /**
     * Cookie
     * @return local resolver
     */
    @Bean(name = "localeResolver")
    public LocaleResolver localeResolver() {
        CookieLocaleResolver localeResolver = new CookieLocaleResolver();
        localeResolver.setCookieName(LOCALE_LANGUAGE_COOKIE);
        // set default locale
        localeResolver.setDefaultLocale(Locale.US);
        // set language tag compliant
        localeResolver.setLanguageTagCompliant(false);
        return localeResolver;
    }

    @Bean
    public LocaleChangeInterceptor localeChangeInterceptor() {
        return new LocaleChangeInterceptor();
    }

    @Bean
    public RateLimitInterceptor createRateLimitInterceptor() {
        return new RateLimitInterceptor(apiConfig.getTrafficControl());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // i18n
        registry.addInterceptor(localeChangeInterceptor());
        ApiConfig.TrafficConfiguration trafficControl = apiConfig.getTrafficControl();
        if (trafficControl.isGlobalSwitch() || trafficControl.isTenantSwitch()) {
            registry.addInterceptor(createRateLimitInterceptor());
        }
        registry.addInterceptor(loginInterceptor())
                .addPathPatterns(LOGIN_INTERCEPTOR_PATH_PATTERN)
                .excludePathPatterns(LOGIN_PATH_PATTERN, REGISTER_PATH_PATTERN,
                        "/swagger-resources/**", "/webjars/**", "/v3/api-docs/**", "/api-docs/**", "/swagger-ui.html",
                        "/doc.html", "/swagger-ui/**", "*.html", "/index.html", "/assets/**", "/icons/**",
                        "/favicon.ico", "/logo.png", "/logo1.png", "/yakable_logo.png", "/wechat_qr.png",
                        "/error", "/oauth2-provider", "/redirect/login/oauth2", "/cookies", "/oidc-providers",
                        "/oauth2/authorization/**", "/login/oauth2/code/**", DATA_SERVICE_RUNTIME_PATH_PATTERN);
        registry.addInterceptor(dataServiceVisibilityInterceptor)
                .addPathPatterns("/projects/*/data-service/**");
        registry.addInterceptor(modelingProjectAccessInterceptor)
                .addPathPatterns("/projects/*/modeling/**", "/projects/*/data-quality/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/static/**").addResourceLocations("classpath:/static/");
        registry.addResourceHandler("doc.html").addResourceLocations("classpath:/META-INF/resources/");
        registry.addResourceHandler("/webjars/**").addResourceLocations("classpath:/META-INF/resources/webjars/");
        registry.addResourceHandler("/**").addResourceLocations("file:web/");
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("redirect:/login");
    }

    /**
     * Turn off suffix-based content negotiation
     *
     * @param configurer configurer
     */
    @Override
    public void configureContentNegotiation(final ContentNegotiationConfigurer configurer) {
        configurer.favorPathExtension(false);
    }
}
