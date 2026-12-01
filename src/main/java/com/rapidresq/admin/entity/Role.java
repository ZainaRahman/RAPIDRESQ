package com.rapidresq.admin.entity;

public enum Role {
    CITIZEN,
    OPERATOR,
    RESCUE_TEAM,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }

    public boolean isStaff() {
        return this == OPERATOR || this == ADMIN;
    }
}
