package com.webliix.crm.customer.service;

import com.webliix.crm.customer.dto.CreateCustomerRequest;
import com.webliix.crm.customer.dto.CustomerResponse;
import com.webliix.crm.customer.entity.Customer;

import java.time.LocalDateTime;

public class CustomerMapper {

    public static Customer toEntity(CreateCustomerRequest request) {
        Customer customer = new Customer();
        customer.setCompanyName(request.getCompanyName());
        customer.setContactPerson(request.getContactPerson());
        customer.setEmail(request.getEmail());
        customer.setPhone(request.getPhone());
        customer.setWebsite(request.getWebsite());
        customer.setGstNumber(request.getGstNumber());
        customer.setAddress(request.getAddress());
        customer.setCity(request.getCity());
        customer.setState(request.getState());
        customer.setCountry(request.getCountry());
        customer.setPreferredCurrency(resolveCurrency(request.getPreferredCurrency(), request.getCountry()));
        customer.setTimezone(resolveTimezone(request.getTimezone(), request.getCountry()));
        customer.setLifetimeValue(request.getLifetimeValue());
        customer.setCustomerSince(request.getCustomerSince());
        customer.setActive(request.getActive() != null ? request.getActive() : true);
        customer.setCreatedAt(LocalDateTime.now());
        customer.setUpdatedAt(LocalDateTime.now());
        return customer;
    }

    public static CustomerResponse toResponse(Customer customer) {
        CustomerResponse response = new CustomerResponse();
        response.setId(customer.getId());
        response.setCompanyName(customer.getCompanyName());
        response.setCustomerCode(customer.getCustomerCode());
        response.setContactPerson(customer.getContactPerson());
        response.setEmail(customer.getEmail());
        response.setPhone(customer.getPhone());
        response.setWebsite(customer.getWebsite());
        response.setGstNumber(customer.getGstNumber());
        response.setAddress(customer.getAddress());
        response.setCity(customer.getCity());
        response.setState(customer.getState());
        response.setCountry(customer.getCountry());
        response.setPreferredCurrency(resolveCurrency(customer.getPreferredCurrency(), customer.getCountry()));
        response.setTimezone(resolveTimezone(customer.getTimezone(), customer.getCountry()));
        response.setLifetimeValue(customer.getLifetimeValue());
        response.setCustomerSince(customer.getCustomerSince());
        response.setActive(customer.getActive());
        response.setCreatedAt(customer.getCreatedAt());
        response.setUpdatedAt(customer.getUpdatedAt());
        return response;
    }

    public static void updateEntity(Customer customer, CreateCustomerRequest request) {
        if (request.getCompanyName() != null) {
            customer.setCompanyName(request.getCompanyName());
        }
        if (request.getContactPerson() != null) {
            customer.setContactPerson(request.getContactPerson());
        }
        if (request.getEmail() != null) {
            customer.setEmail(request.getEmail());
        }
        if (request.getPhone() != null) {
            customer.setPhone(request.getPhone());
        }
        if (request.getWebsite() != null) {
            customer.setWebsite(request.getWebsite());
        }
        if (request.getGstNumber() != null) {
            customer.setGstNumber(request.getGstNumber());
        }
        if (request.getAddress() != null) {
            customer.setAddress(request.getAddress());
        }
        if (request.getCity() != null) {
            customer.setCity(request.getCity());
        }
        if (request.getState() != null) {
            customer.setState(request.getState());
        }
        if (request.getCountry() != null) {
            customer.setCountry(request.getCountry());
        }
        if (request.getPreferredCurrency() != null && !request.getPreferredCurrency().isBlank()) {
            customer.setPreferredCurrency(request.getPreferredCurrency().trim().toUpperCase());
        } else if (customer.getPreferredCurrency() == null || customer.getPreferredCurrency().isBlank()) {
            customer.setPreferredCurrency(resolveCurrency(null, customer.getCountry()));
        }
        if (request.getTimezone() != null && !request.getTimezone().isBlank()) {
            customer.setTimezone(request.getTimezone().trim());
        } else if (customer.getTimezone() == null || customer.getTimezone().isBlank()) {
            customer.setTimezone(resolveTimezone(null, customer.getCountry()));
        }
        if (request.getLifetimeValue() != null) {
            customer.setLifetimeValue(request.getLifetimeValue());
        }
        if (request.getCustomerSince() != null) {
            customer.setCustomerSince(request.getCustomerSince());
        }
        if (request.getActive() != null) {
            customer.setActive(request.getActive());
        }
        customer.setUpdatedAt(LocalDateTime.now());
    }

    public static String resolveCurrency(String preferredCurrency, String country) {
        if (preferredCurrency != null && !preferredCurrency.isBlank()) {
            return preferredCurrency.trim().toUpperCase();
        }
        if (country != null) {
            String c = country.trim().toLowerCase();
            if (c.equals("india") || c.equals("in") || c.equals("ind")) return "INR";
            if (c.contains("united kingdom") || c.equals("uk") || c.equals("gb")) return "GBP";
            if (c.contains("uae") || c.contains("dubai") || c.contains("united arab emirates")) return "AED";
            if (c.contains("canada")) return "CAD";
            if (c.contains("australia")) return "AUD";
            if (c.contains("singapore")) return "SGD";
            if (c.contains("germany") || c.contains("france") || c.contains("europe")) return "EUR";
        }
        return "USD";
    }

    public static String resolveTimezone(String timezone, String country) {
        if (timezone != null && !timezone.isBlank()) {
            return timezone.trim();
        }
        if (country != null) {
            String c = country.trim().toLowerCase();
            if (c.equals("india") || c.equals("in") || c.equals("ind")) return "Asia/Kolkata";
            if (c.contains("united kingdom") || c.equals("uk") || c.equals("gb")) return "Europe/London";
            if (c.contains("uae") || c.contains("dubai") || c.contains("united arab emirates")) return "Asia/Dubai";
            if (c.contains("australia")) return "Australia/Sydney";
            if (c.contains("singapore")) return "Asia/Singapore";
            if (c.contains("united states") || c.equals("us") || c.equals("usa")) return "America/New_York";
            if (c.contains("canada")) return "America/Toronto";
        }
        return "UTC";
    }
}
