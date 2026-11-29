package de.jawollo07.whitelistPlugin;

public record WhitelistEntry(String uuid, 
        String username, 
        String addedBy, 
        long addedAt, 
        Long expiresAt, 
        String reason
    ) {}   