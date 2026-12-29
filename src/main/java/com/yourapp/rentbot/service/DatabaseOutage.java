package com.yourapp.rentbot.service;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLException;

final class DatabaseOutage {
    private DatabaseOutage() {}

    static void propagate(Exception error) {
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof DataAccessResourceFailureException failure) throw failure;
            if (cause instanceof CannotCreateTransactionException failure) throw failure;
            if (cause instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().startsWith("08")) {
                throw new DataAccessResourceFailureException("Database connection lost", error);
            }
        }
    }
}
