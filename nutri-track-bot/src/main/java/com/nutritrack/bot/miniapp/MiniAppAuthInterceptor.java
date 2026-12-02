package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.core.UpdateProcessor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * Validates Telegram {@code initData} on every {@code /api/miniapp/**} call. The client sends it as
 * {@code Authorization: tma <initData>} (the raw {@code Telegram.WebApp.initData} string). Invalid or missing
 * data → 401 with {@code {"error":"unauthorized"}}; the reason is only logged.
 */
public class MiniAppAuthInterceptor implements HandlerInterceptor {

    public static final String SCHEME = "tma ";
    static final String USER_ATTRIBUTE = MiniAppAuthInterceptor.class.getName() + ".user";

    private static final Logger logger = LoggerFactory.getLogger(MiniAppAuthInterceptor.class);

    private final InitDataValidator validator;

    public MiniAppAuthInterceptor(InitDataValidator validator) {
        this.validator = validator;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if ("OPTIONS".equals(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        String initData = header != null && header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())
                ? header.substring(SCHEME.length()) : null;
        try {
            InitDataValidator.InitData data = validator.validate(initData);
            request.setAttribute(USER_ATTRIBUTE, data.user());
            MDC.put(UpdateProcessor.MDC_USER_ID, String.valueOf(data.user().id()));
            return true;
        } catch (InitDataValidator.InvalidInitDataException e) {
            logger.info("Mini App request {} {} refused: {}", request.getMethod(), request.getRequestURI(), e.failure());
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"unauthorized\"}");
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        MDC.remove(UpdateProcessor.MDC_USER_ID);
    }
}
