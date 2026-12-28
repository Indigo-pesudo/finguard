package com.finguard.identity.internal;

import com.finguard.identity.UserDirectory;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
class UserDirectoryService implements UserDirectory {

    private final UserRepository users;

    UserDirectoryService(UserRepository users) {
        this.users = users;
    }

    @Override
    public Optional<UserSummary> findByEmail(String email) {
        return users.findByEmail(Emails.normalize(email)).map(UserDirectoryService::summary);
    }

    @Override
    public Map<UUID, UserSummary> findAll(Collection<UUID> ids) {
        return users.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, UserDirectoryService::summary));
    }

    @Override
    public UserSummary get(UUID id) {
        return users.findById(id).map(UserDirectoryService::summary).orElseThrow();
    }

    private static UserSummary summary(User user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getDisplayName());
    }
}
