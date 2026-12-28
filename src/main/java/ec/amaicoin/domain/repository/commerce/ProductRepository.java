package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Product;
import ec.amaicoin.domain.enums.ProductType;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface ProductRepository extends ReadOnlyRepository<Product, UUID>, SavingRepository<Product> {

    Slice<Product> findAllByOrderByName(Pageable page);

    Slice<Product> findByTypeOrderByName(ProductType type, Pageable page);
}
