package com.adventurebook.player;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.WebUtils;

import java.util.List;

/** Gives a controller method with a {@link Player} parameter the player who is logged in, or null for a guest. */
@Configuration
class LoginConfiguration implements WebMvcConfigurer {

    private final Logins logins;

    LoginConfiguration(Logins logins) {
        this.logins = logins;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new PlayerResolver(logins));
    }

    record PlayerResolver(Logins logins) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.getParameterType().equals(Player.class);
        }

        @Override
        public Player resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                NativeWebRequest request, WebDataBinderFactory binderFactory) {
            Cookie cookie = WebUtils.getCookie(
                    request.getNativeRequest(HttpServletRequest.class), PlayerController.LOGIN_COOKIE);
            return cookie == null ? null : logins.find(cookie.getValue()).orElse(null);
        }
    }
}
