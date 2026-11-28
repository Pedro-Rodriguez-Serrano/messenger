package dev.pedro.messenger.contacts.internal;

import dev.pedro.messenger.contacts.ContactDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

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
}