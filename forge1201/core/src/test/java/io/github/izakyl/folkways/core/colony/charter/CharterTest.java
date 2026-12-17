package io.github.izakyl.folkways.core.colony.charter;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.Test;

import static org.junit.Assert.*;

public class CharterTest {
    @Test
    public void pendingInvitationSurvivesSaveAndJoiningOnceTransfersFounding() {
        UUID owner = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        Charter sent = Charter.founded("Village", owner).inviting(guest, owner).told(guest);
        Charter read = Charter.load(sent.save());
        assertEquals(sent, read);
        assertTrue(read.invitation(guest).orElseThrow().told());
        assertFalse(read.member(guest));

        Charter joined = read.with(guest).with(guest);
        assertTrue(joined.invitation(guest).isEmpty());
        assertEquals(List.of(owner, guest), joined.members());
        Charter left = joined.without(owner);
        assertTrue(left.founder(guest));
        assertFalse(left.member(owner));
    }

    @Test
    public void entrustingClearsInvitationsAndStoresTheTeamRosterForRelease() {
        UUID owner = UUID.randomUUID();
        UUID partyOwner = UUID.randomUUID();
        UUID party = UUID.randomUUID();
        Charter entrusted = Charter.founded("Village", owner).inviting(UUID.randomUUID(), owner)
            .keptBy(Optional.of(party)).heard(partyOwner, List.of(owner, partyOwner));
        Charter read = Charter.load(entrusted.save());
        assertEquals(Optional.of(party), read.team());
        assertTrue(read.invited().isEmpty());

        Charter released = read.keptBy(Optional.empty());
        assertTrue(released.founder(partyOwner));
        assertTrue(released.member(owner));
        assertTrue(released.team().isEmpty());
    }
}
