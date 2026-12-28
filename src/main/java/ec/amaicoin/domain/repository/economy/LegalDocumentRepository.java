package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.LegalDocument;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface LegalDocumentRepository extends ReadOnlyRepository<LegalDocument, UUID> {

    Slice<LegalDocument> findAllByOrderByPublishedAtDesc(Pageable page);

    /** La última versión de cada documento. */
    @Query("""
            select d from LegalDocument d
             where d.version = (select max(x.version) from LegalDocument x where x.code = d.code)
             order by d.code""")
    List<LegalDocument> findCurrent();
}
