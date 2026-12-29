package com.itexpert.content.core.endpoints;

import com.itexpert.content.core.handlers.UserHandler;
import com.itexpert.content.core.models.auth.RoleEnum;
import com.itexpert.content.lib.models.UserPassword;
import com.itexpert.content.lib.models.UserPost;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Slf4j
@RestController
@RequestMapping(value = "/v0/users")
public class UserEndPoint {

    private final UserHandler userHandler;

    public UserEndPoint(UserHandler userHandler) {
        this.userHandler = userHandler;
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(RoleEnum.ADMIN.name()));
    }

    @GetMapping("/")
    public Flux<UserPost> findAll(Authentication authentication) {
        if (isAdmin(authentication)) {
            return userHandler.findAll();
        }
        return Flux.empty();
    }

    @GetMapping(value = "/id/{id}")
    public Mono<ResponseEntity<UserPost>> findById(@PathVariable UUID id, Authentication authentication) {
        if (!isAdmin(authentication)) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        }
        return userHandler.findById(id)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(new ResponseEntity<>(HttpStatus.NOT_FOUND));
    }

    @GetMapping(value = "/email/{email}")
    public Mono<ResponseEntity<UserPost>> findByEmail(@PathVariable String email, Authentication authentication) {
        if (!isAdmin(authentication) && !authentication.getName().equals(email)) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        }
        return userHandler.findByEmail(email)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(new ResponseEntity<>(HttpStatus.NOT_FOUND));
    }

    @PostMapping("/")
    public Mono<ResponseEntity<UserPost>> save(@RequestBody(required = true) UserPost user, Authentication authentication) {
        if (isAdmin(authentication)) {
            return userHandler.save(user)
                    .map(ResponseEntity::ok);
        }

        if (user.getId() == null) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).<UserPost>build());
        }

        return userHandler.findById(user.getId())
                .flatMap(existing -> {
                    if (!existing.getEmail().equals(authentication.getName())) {
                        return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).<UserPost>build());
                    }
                    UserPost allowed = UserPost.builder()
                            .id(existing.getId())
                            .email(existing.getEmail())
                            .password(existing.getPassword())
                            .validated(existing.getValidated())
                            .roles(existing.getRoles())
                            .projects(existing.getProjects())
                            .params(existing.getParams())
                            .firstname(user.getFirstname())
                            .lastname(user.getLastname())
                            .build();
                    return userHandler.save(allowed)
                            .map(ResponseEntity::ok);
                })
                .defaultIfEmpty(ResponseEntity.status(HttpStatus.FORBIDDEN).<UserPost>build());
    }

    @PostMapping(value = "/password")
    public Mono<ResponseEntity<Boolean>> changePassword(@RequestBody(required = true) UserPassword userPassword, Authentication authentication) {
        if (isAdmin(authentication)) {
            return userHandler.changePassword(userPassword)
                    .map(ResponseEntity::ok);
        }
        return userHandler.findById(UUID.fromString(userPassword.getUserId()))
                .flatMap(user -> {
                    if (user.getEmail().equals(authentication.getName())) {
                        return userHandler.changePassword(userPassword)
                                .map(ResponseEntity::ok);
                    }
                    return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).body(false));
                })
                .defaultIfEmpty(ResponseEntity.status(HttpStatus.FORBIDDEN).body(false));
    }

    @DeleteMapping(value = "/id/{id}")
    public Mono<ResponseEntity<Boolean>> delete(@PathVariable String id, Authentication authentication) {
        if (!isAdmin(authentication)) {
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN).body(false));
        }
        return userHandler.delete(UUID.fromString(id))
                .map(ResponseEntity::ok);
    }

    @PostMapping("/subscribe")
    public Mono<ResponseEntity<Boolean>> subscribe(@RequestBody(required = true) UserPost userPost) {
        return this.userHandler.subscribe(userPost, Boolean.FALSE)
                .map(result -> true)
                .map(ResponseEntity::ok)
                .defaultIfEmpty(ResponseEntity.status(HttpStatus.CONFLICT).body(false));
    }
}