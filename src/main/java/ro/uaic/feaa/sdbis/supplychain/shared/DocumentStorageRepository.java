package ro.uaic.feaa.sdbis.supplychain.shared;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
@RepositoryRestResource(collectionResourceRel = "documente-data", path = "documente-data")
public interface DocumentStorageRepository extends JpaRepository<DocumentAtasatEntity, UUID> {
    List<DocumentMetadataView> findMetadataByReferintaIdOrderByDataIncarcareDesc(UUID referintaId);
    List<DocumentMetadataView> findMetadataByTipDocumentOrderByDataIncarcareDesc(String tipDocument);
    List<DocumentAtasatEntity> findByReferintaIdOrderByDataIncarcareDesc(UUID referintaId);
}

