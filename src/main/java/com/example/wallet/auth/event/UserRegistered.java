package com.example.wallet.auth.event;

/**
 * Published in-process, inside the registration transaction, once a USER row exists. Other features
 * (the wallet) react to it without {@code auth} knowing about them, so {@code auth} never depends
 * on {@code wallet}.
 *
 * @param userId id of the new user
 * @param username normalized (lower-case) username
 */
public record UserRegistered(long userId, String username) {}
