package com.webliix.crm.lead.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VeytableLeadRequest {

    @NotBlank(message = "Restaurant Name is required")
    @JsonAlias({"restaurant_name", "restaurantName", "companyName", "company_name"})
    private String restaurantName;

    @NotBlank(message = "Your Name is required")
    @JsonAlias({"name", "your_name", "yourName", "contactPerson", "contact_person"})
    private String yourName;

    @NotBlank(message = "Work Email Address is required")
    @Email(message = "Valid email is required")
    @JsonAlias({"email", "work_email", "workEmail"})
    private String workEmail;

    @JsonAlias({"phone", "phone_number", "phoneNumber"})
    private String phoneNumber;

    @JsonAlias({"howCanWeHelp", "how_can_we_help", "message", "helpDetails", "help_details", "requirements"})
    private String howCanWeHelp;

    @AssertTrue(message = "You must agree to be contacted by Veytable regarding this enquiry")
    @JsonAlias({"agreedToContact", "agreed_to_contact", "agreement", "terms_accepted"})
    private Boolean agreedToContact;

    // Anti-spam bot trap honeypot field (hidden from real users, filled only by bots)
    @JsonAlias({"hp_field", "honeypot", "website", "bot_trap", "hp_restaurant_check"})
    private String honeypot;

    // Optional frontend timestamp (to detect automated submission bots)
    private Long submissionTimestamp;
}
