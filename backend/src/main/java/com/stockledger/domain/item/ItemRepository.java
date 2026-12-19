package com.stockledger.domain.item;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ItemRepository extends JpaRepository<Item, Long>, ItemRepositoryCustom {

    Optional<Item> findByIdAndStoreId(Long id, Long storeId);

    List<Item> findAllByStoreIdAndIdIn(Long storeId, Collection<Long> ids);

    boolean existsByStoreIdAndSku(Long storeId, String sku);

    boolean existsByStoreIdAndBarcode(Long storeId, String barcode);

    boolean existsByStoreIdAndBarcodeAndIdNot(Long storeId, String barcode, Long id);

    @Query("select i.sku from Item i where i.storeId = :storeId and i.sku in :skus")
    Set<String> findSkus(@Param("storeId") Long storeId, @Param("skus") Collection<String> skus);

    @Query("select i.barcode from Item i where i.storeId = :storeId and i.barcode in :barcodes")
    Set<String> findBarcodes(@Param("storeId") Long storeId, @Param("barcodes") Collection<String> barcodes);
}
