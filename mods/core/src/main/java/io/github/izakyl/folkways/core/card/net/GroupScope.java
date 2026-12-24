package io.github.izakyl.folkways.core.card.net;

/** The kind of member in a group. Bind and clear act on the opposite side's operator list. */
public enum GroupScope {
    FACILITY("facilities"),
    RESIDENT("residents");

    private final String members;

    GroupScope(String members) {
        this.members = members;
    }

    public String members() {
        return members;
    }
}
