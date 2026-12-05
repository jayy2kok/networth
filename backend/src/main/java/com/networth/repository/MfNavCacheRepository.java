package com.networth.repository;

import com.networth.model.document.MfNavCacheDocument;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for cached mutual fund NAV data. */
public interface MfNavCacheRepository extends MongoRepository<MfNavCacheDocument, String> {

  /** Finds the cached NAV entry for an AMFI scheme code. */
  Optional<MfNavCacheDocument> findBySchemeCode(String schemeCode);
}
