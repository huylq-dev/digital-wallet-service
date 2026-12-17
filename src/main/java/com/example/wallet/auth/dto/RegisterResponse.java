package com.example.wallet.auth.dto;

/** Result of a successful registration. The wallet is read later through the wallet endpoints. */
public record RegisterResponse(long userId, String username) {}
