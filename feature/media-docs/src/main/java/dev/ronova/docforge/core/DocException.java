// SPDX-License-Identifier: GPL-3.0-only
// Adapted from DocForge (RonovaDev), revision 3be336c5d95edf71e4cb39b6309a182c4f684f07.
package dev.ronova.docforge.core;

/** Понятная пользователю ошибка чтения или правки документа. */
public class DocException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DocException(String message) {
        super(message);
    }

    public DocException(String message, Throwable cause) {
        super(message, cause);
    }
}
