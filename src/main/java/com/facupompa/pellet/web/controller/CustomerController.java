package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.CreateCustomerRequest;
import com.facupompa.pellet.domain.dto.CustomerBalanceResponse;
import com.facupompa.pellet.domain.dto.CustomerResponse;
import com.facupompa.pellet.domain.service.CustomerService;
import com.facupompa.pellet.domain.dto.CustomerSalePageResponse;
import com.facupompa.pellet.domain.service.SaleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;

    private final SaleService saleService;

    public CustomerController(CustomerService customerService, SaleService saleService) {
        this.saleService = saleService;
        this.customerService = customerService;
    }

    @GetMapping("/{customerId}")
    ResponseEntity<CustomerResponse> findCustomerById(@PathVariable Long customerId) {
        CustomerResponse customerResponse = customerService.findCustomerById(customerId);

        return new ResponseEntity<>(customerResponse, HttpStatus.OK);
    }

    @GetMapping("/{customerId}/sales")
    CustomerSalePageResponse findSalesByCustomerId(@PathVariable Long customerId,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return saleService.findSalesByCustomerId(customerId, page, size);
    }

    @PostMapping
    ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CreateCustomerRequest createCustomerRequest) {
        CustomerResponse customer = customerService.createCustomer(createCustomerRequest);
        return new ResponseEntity<>(customer, HttpStatus.CREATED);
    }

    @GetMapping("/{customerId}/balance")
    ResponseEntity<CustomerBalanceResponse> findCustomerBalanceById (@PathVariable Long customerId){
        CustomerBalanceResponse balance = customerService.findCustomerBalanceById(customerId);

        return new ResponseEntity<>(balance, HttpStatus.OK);
    }
}
