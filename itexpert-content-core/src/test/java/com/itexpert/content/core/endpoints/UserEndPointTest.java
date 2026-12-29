package com.itexpert.content.core.endpoints;

import com.itexpert.content.core.handlers.UserHandler;
import com.itexpert.content.core.models.auth.RoleEnum;
import com.itexpert.content.lib.models.UserPassword;
import com.itexpert.content.lib.models.UserPost;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class UserEndPointTest {

    @Mock
    private UserHandler userHandler;

    @InjectMocks
    private UserEndPoint userEndPoint;

    private UUID userId;
    private String userEmail;
    private Authentication adminAuth;
    private Authentication readerAuth;

    @BeforeEach
    public void setUp() {
        userId = UUID.randomUUID();
        userEmail = "test@example.com";
        adminAuth = new UsernamePasswordAuthenticationToken(
                "admin@example.com", null,
                List.of(new SimpleGrantedAuthority(RoleEnum.ADMIN.name())));
        readerAuth = new UsernamePasswordAuthenticationToken(
                userEmail, null,
                List.of(new SimpleGrantedAuthority(RoleEnum.READER.name())));
    }

    private UserPost buildUser(String email) {
        UserPost u = new UserPost();
        u.setId(userId);
        u.setEmail(email);
        return u;
    }

    @Test
    public void testFindAllAsAdmin() {
        when(userHandler.findAll()).thenReturn(Flux.just(buildUser(userEmail)));

        StepVerifier.create(userEndPoint.findAll(adminAuth))
                .expectNextCount(1)
                .verifyComplete();

        verify(userHandler, times(1)).findAll();
    }

    @Test
    public void testFindAllAsReader() {
        StepVerifier.create(userEndPoint.findAll(readerAuth))
                .verifyComplete();

        verify(userHandler, never()).findAll();
    }

    @Test
    public void testFindByIdAsAdmin() {
        when(userHandler.findById(userId)).thenReturn(Mono.just(buildUser(userEmail)));

        StepVerifier.create(userEndPoint.findById(userId, adminAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertEquals(userEmail, resp.getBody().getEmail());
                })
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
    }

    @Test
    public void testFindByIdAsReader() {
        StepVerifier.create(userEndPoint.findById(userId, readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, never()).findById(any());
    }

    @Test
    public void testFindByIdNotFoundAsAdmin() {
        when(userHandler.findById(userId)).thenReturn(Mono.empty());

        StepVerifier.create(userEndPoint.findById(userId, adminAuth))
                .assertNext(resp -> assertEquals(HttpStatus.NOT_FOUND, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
    }

    @Test
    public void testFindByEmailAsAdmin() {
        when(userHandler.findByEmail(userEmail)).thenReturn(Mono.just(buildUser(userEmail)));

        StepVerifier.create(userEndPoint.findByEmail(userEmail, adminAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertEquals(userEmail, resp.getBody().getEmail());
                })
                .verifyComplete();

        verify(userHandler, times(1)).findByEmail(userEmail);
    }

    @Test
    public void testFindByEmailAsOtherUser() {
        StepVerifier.create(userEndPoint.findByEmail("other@example.com", readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, never()).findByEmail(any());
    }

    @Test
    public void testFindByEmailNotFoundAsAdmin() {
        when(userHandler.findByEmail(userEmail)).thenReturn(Mono.empty());

        StepVerifier.create(userEndPoint.findByEmail(userEmail, adminAuth))
                .assertNext(resp -> assertEquals(HttpStatus.NOT_FOUND, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, times(1)).findByEmail(userEmail);
    }

    @Test
    public void testSaveAsAdmin() {
        UserPost user = buildUser(userEmail);
        when(userHandler.save(any(UserPost.class))).thenReturn(Mono.just(user));

        StepVerifier.create(userEndPoint.save(user, adminAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertEquals(userEmail, resp.getBody().getEmail());
                })
                .verifyComplete();

        verify(userHandler, times(1)).save(any(UserPost.class));
    }

    @Test
    public void testSaveAsReader() {
        UserPost user = UserPost.builder()
                .email(userEmail)
                .firstname("NewFirst")
                .lastname("NewLast")
                .build();

        StepVerifier.create(userEndPoint.save(user, readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, never()).findById(any());
        verify(userHandler, never()).save(any());
    }

    @Test
    public void testChangePasswordAsAdmin() {
        UserPassword up = new UserPassword();
        up.setUserId(userId.toString());
        up.setPassword("old");
        up.setNewPassword("new");

        when(userHandler.changePassword(any(UserPassword.class))).thenReturn(Mono.just(true));

        StepVerifier.create(userEndPoint.changePassword(up, adminAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertTrue(resp.getBody());
                })
                .verifyComplete();

        verify(userHandler, times(1)).changePassword(any(UserPassword.class));
    }

    @Test
    public void testChangePasswordAsSameUser() {
        UserPost user = buildUser(userEmail);
        UserPassword up = new UserPassword();
        up.setUserId(userId.toString());
        up.setPassword("old");
        up.setNewPassword("new");

        when(userHandler.findById(userId)).thenReturn(Mono.just(user));
        when(userHandler.changePassword(any(UserPassword.class))).thenReturn(Mono.just(true));

        StepVerifier.create(userEndPoint.changePassword(up, readerAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertTrue(resp.getBody());
                })
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
        verify(userHandler, times(1)).changePassword(any(UserPassword.class));
    }

    @Test
    public void testChangePasswordAsOtherUser() {
        UserPost user = buildUser("other@example.com");
        UserPassword up = new UserPassword();
        up.setUserId(userId.toString());
        up.setPassword("old");
        up.setNewPassword("new");

        when(userHandler.findById(userId)).thenReturn(Mono.just(user));

        StepVerifier.create(userEndPoint.changePassword(up, readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
        verify(userHandler, never()).changePassword(any());
    }

    @Test
    public void testChangePasswordUserNotFound() {
        UserPassword up = new UserPassword();
        up.setUserId(userId.toString());
        up.setPassword("old");
        up.setNewPassword("new");

        when(userHandler.findById(userId)).thenReturn(Mono.empty());

        StepVerifier.create(userEndPoint.changePassword(up, readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
        verify(userHandler, never()).changePassword(any());
    }

    @Test
    public void testDeleteAsAdmin() {
        when(userHandler.delete(userId)).thenReturn(Mono.just(true));

        StepVerifier.create(userEndPoint.delete(userId.toString(), adminAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertTrue(resp.getBody());
                })
                .verifyComplete();

        verify(userHandler, times(1)).delete(userId);
    }

    @Test
    public void testDeleteAsReader() {
        StepVerifier.create(userEndPoint.delete(userId.toString(), readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, never()).delete(any());
    }

    @Test
    public void testSubscribeSuccess() {
        UserPost user = buildUser(userEmail);
        when(userHandler.subscribe(any(UserPost.class), eq(Boolean.FALSE)))
                .thenReturn(Mono.just(new UserPost()));

        StepVerifier.create(userEndPoint.subscribe(user))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    assertTrue(resp.getBody());
                })
                .verifyComplete();

        verify(userHandler, times(1)).subscribe(any(UserPost.class), eq(Boolean.FALSE));
    }

    @Test
    public void testSubscribeConflict() {
        UserPost user = buildUser(userEmail);
        when(userHandler.subscribe(any(UserPost.class), eq(Boolean.FALSE)))
                .thenReturn(Mono.empty());

        StepVerifier.create(userEndPoint.subscribe(user))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.CONFLICT, resp.getStatusCode());
                    assertFalse(resp.getBody());
                })
                .verifyComplete();

        verify(userHandler, times(1)).subscribe(any(UserPost.class), eq(Boolean.FALSE));
    }

    @Test
    public void testSaveAsReaderSameUserUpdatesOnlyFirstnameLastname() {
        UserPost existing = UserPost.builder()
                .id(userId)
                .email(userEmail)
                .password("encodedPwd")
                .validated(Boolean.TRUE)
                .roles(List.of(RoleEnum.READER.name()))
                .projects(List.of("project-1"))
                .firstname("OldFirst")
                .lastname("OldLast")
                .build();

        UserPost submitted = UserPost.builder()
                .id(userId)
                .email(userEmail)
                .password("hackedPwd")
                .validated(Boolean.FALSE)
                .roles(List.of(RoleEnum.ADMIN.name()))
                .projects(List.of("project-2"))
                .firstname("NewFirst")
                .lastname("NewLast")
                .build();

        when(userHandler.findById(userId)).thenReturn(Mono.just(existing));
        when(userHandler.save(any(UserPost.class))).thenAnswer(inv -> Mono.just(inv.getArgument(0)));

        StepVerifier.create(userEndPoint.save(submitted, readerAuth))
                .assertNext(resp -> {
                    assertEquals(HttpStatus.OK, resp.getStatusCode());
                    UserPost saved = resp.getBody();
                    assertEquals("NewFirst", saved.getFirstname());
                    assertEquals("NewLast", saved.getLastname());
                    assertEquals("encodedPwd", saved.getPassword());
                    assertEquals(Boolean.TRUE, saved.getValidated());
                    assertEquals(List.of(RoleEnum.READER.name()), saved.getRoles());
                    assertEquals(List.of("project-1"), saved.getProjects());
                    assertEquals(userEmail, saved.getEmail());
                })
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
        verify(userHandler, times(1)).save(any(UserPost.class));
    }

    @Test
    public void testSaveAsReaderOtherUserForbidden() {
        UserPost existing = UserPost.builder()
                .id(userId)
                .email("other@example.com")
                .firstname("OtherFirst")
                .lastname("OtherLast")
                .build();

        UserPost submitted = UserPost.builder()
                .id(userId)
                .email("other@example.com")
                .firstname("HackedFirst")
                .lastname("HackedLast")
                .build();

        when(userHandler.findById(userId)).thenReturn(Mono.just(existing));

        StepVerifier.create(userEndPoint.save(submitted, readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, times(1)).findById(userId);
        verify(userHandler, never()).save(any());
    }

    @Test
    public void testSaveAsReaderWithoutIdForbidden() {
        UserPost submitted = UserPost.builder()
                .email(userEmail)
                .firstname("NewFirst")
                .lastname("NewLast")
                .build();

        StepVerifier.create(userEndPoint.save(submitted, readerAuth))
                .assertNext(resp -> assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode()))
                .verifyComplete();

        verify(userHandler, never()).findById(any());
        verify(userHandler, never()).save(any());
    }
}