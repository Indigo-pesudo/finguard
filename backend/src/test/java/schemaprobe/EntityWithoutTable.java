package schemaprobe;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Test-only entity with no migration. It lives outside com.finguard so the application never scans it. */
@Entity
public class EntityWithoutTable {

    @Id
    Long id;
}
