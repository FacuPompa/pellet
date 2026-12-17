package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.AccountMovementPageResponse;
import com.facupompa.pellet.domain.exception.CustomerNotFoundException;
import com.facupompa.pellet.domain.exception.InvalidPaginationException;
import com.facupompa.pellet.persistence.repository.AccountMovementRepository;
import com.facupompa.pellet.persistence.repository.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AccountMovementService {
    private final CustomerRepository customers;
    private final AccountMovementRepository movements;

    public AccountMovementService(CustomerRepository customers, AccountMovementRepository movements) {
        this.customers = customers;
        this.movements = movements;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountMovementPageResponse findByCustomer(Long customerId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidPaginationException();
        }
        if (!customers.existsById(customerId)) {
            throw new CustomerNotFoundException(customerId);
        }
        long total = movements.count(customerId);
        long offset = (long) page * size;
        var content = offset >= total ? List.<AccountMovementPageResponse.Movement>of()
                : movements.findPage(customerId, offset, size);
        long totalPages = Math.ceilDiv(total, size);
        return new AccountMovementPageResponse(content, page, size, total, totalPages, page + 1L >= totalPages);
    }
}
