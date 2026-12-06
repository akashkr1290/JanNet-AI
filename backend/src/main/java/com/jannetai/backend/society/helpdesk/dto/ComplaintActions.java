package com.jannetai.backend.society.helpdesk.dto;

/** Buttons the app may show for one complaint and viewer; every action is checked again on the server. */
public record ComplaintActions(
        boolean canCancel,
        boolean canClose,
        boolean canReopen,
        boolean canSetCategory,
        boolean canAssign,
        boolean canStart,
        boolean canResolve
) {
}
