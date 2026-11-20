package com.walletledger.ratelimit;

import com.walletledger.context.UserContext;
import com.walletledger.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ProblemDetail;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MoneyMovementRateLimitInterceptorTest {

    private RateLimitService rateLimitService;
    private MoneyMovementRateLimitInterceptor interceptor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse servletResponse;

    @BeforeEach
    void setUp() {
        rateLimitService = mock(RateLimitService.class);
        interceptor = new MoneyMovementRateLimitInterceptor(rateLimitService);
        request = new MockHttpServletRequest("POST", "/api/v1/transfers");
        servletResponse = new MockHttpServletResponse();
        UserContext.setUserId(request,
                UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"));
    }

    @Test
    void allowsPostWhenMoneyMovementRateLimitAllowsIt() {
        String key = "walletledger:rate:money:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        when(rateLimitService.checkMoneyMovement(key))
                .thenReturn(new RedisTokenBucketRateLimiter.Decision(true, 0));

        assertTrue(interceptor.preHandle(request, servletResponse, new Object()));

        verify(rateLimitService).checkMoneyMovement(key);
    }

    @Test
    void rejectsPostWith429AndRetryAfterHeader() {
        String key = "walletledger:rate:money:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        when(rateLimitService.checkMoneyMovement(key))
                .thenReturn(new RedisTokenBucketRateLimiter.Decision(false, 7));

        RateLimitExceededException exception = assertThrows(
                RateLimitExceededException.class,
                () -> interceptor.preHandle(request, servletResponse, new Object()));

        ResponseEntity<ProblemDetail> response =
                new GlobalExceptionHandler().handleApiException(exception, request);

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
        assertEquals("7", response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER));
        verify(rateLimitService).checkMoneyMovement(key);
    }

    @Test
    void skipsRateLimitForNonPostRequests() {
        request.setMethod("GET");

        assertTrue(interceptor.preHandle(request, servletResponse, new Object()));

        verifyNoInteractions(rateLimitService);
    }
}
