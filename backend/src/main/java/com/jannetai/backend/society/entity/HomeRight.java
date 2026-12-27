package com.jannetai.backend.society.entity;

/** What a person may do for their flat. Owners and co-owners may always do everything. */
public enum HomeRight {
    /** Answer the guard: let a visitor in or not. */
    ADMIT,
    /** Make entry codes for guests. */
    MAKE_CODES,
    /** Daily help, gate passes and vehicles. */
    MANAGE_HELP,
    /** Pay the maintenance bills. */
    PAY
}
