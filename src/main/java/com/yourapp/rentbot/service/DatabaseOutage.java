package com.yourapp.rentbot.service;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLException;

final class DatabaseOutage {
    private DatabaseOutage() {}

    static void propagate(Exception error) {
        RuntimeException failure = connectionFailure(error);
        if (failure != null) throw failure;
    }

    static RuntimeException connectionFailure(Exception error) {
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable cause = error; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof DataAccessResourceFailureException failure) return failure;
            if (cause instanceof CannotCreateTransactionException failure) return failure;
            if (cause instanceof SQLException sql && sql.getSQLState() != null
                    && sql.getSQLState().startsWith("08")) {
                return new DataAccessResourceFailureException("Database connection lost", error);
            }
        }
        return null;
    }
}
