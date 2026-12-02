package dev.pedro.messenger.contacts.internal;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContactDirectoryServiceTest {

    private final ContactRepository repo = mock(ContactRepository.class);
    private final ContactDirectoryService service = new ContactDirectoryService(repo);

    @Test
    void friendIdsReturnsTheOtherEndOfEachFriendship() {
        UUID ana = UUID.randomUUID();
        UUID pepe = UUID.randomUUID();
        UUID luis = UUID.randomUUID();
        // Ana inició una amistad con Pepe, y Luis inició otra con Ana
        when(repo.findFriendships(ana)).thenReturn(List.of(new Contact(ana, pepe), new Contact(luis, ana)));

        assertThat(service.friendIds(ana)).containsExactlyInAnyOrder(pepe, luis);
    }
}