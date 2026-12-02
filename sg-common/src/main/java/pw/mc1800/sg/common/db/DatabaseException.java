package pw.mc1800.sg.common.db;

import java.sql.SQLException;

/** 包装 SQLException，方便在 CompletableFuture 里传递。 */
public final class DatabaseException extends RuntimeException {
    public DatabaseException(SQLException cause) {
        super(cause.getMessage(), cause);
    }
}
