package at.schoolhub.files;

import io.quarkus.narayana.jta.QuarkusTransaction;

final class StoredFileKey {

    private StoredFileKey() {
    }

    static String of(long fileId) {
        return QuarkusTransaction.requiringNew().call(() -> StoredFile.<StoredFile>findById(fileId).storageKey);
    }
}
