package dev.erikestr.security.auth.exception;

public class EmailAlreadyRegisteredException extends RuntimeException {

    public EmailAlreadyRegisteredException(String email) {
        super("Email '" + email + "' is already registered");
    }

}
