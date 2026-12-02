package dev.pedro.messenger.contacts.internal;

import dev.pedro.messenger.contacts.ContactDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ContactDirectoryService implements ContactDirectory {

    private final ContactRepository contacts;

    public ContactDirectoryService(ContactRepository contacts) {
        this.contacts = contacts;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean areFriends(UUID a, UUID b) {
        return contacts.findBetween(a, b).filter(Contact::isAccepted).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> friendIds(UUID userId) {
        return contacts.findFriendships(userId).stream()
                .map(c -> c.otherThan(userId))
                .collect(Collectors.toSet());
    }
}