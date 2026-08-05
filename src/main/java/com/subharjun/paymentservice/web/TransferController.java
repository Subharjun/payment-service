package com.subharjun.paymentservice.web;

import com.subharjun.paymentservice.domain.Transfer;
import com.subharjun.paymentservice.service.TransferService;
import com.subharjun.paymentservice.web.dto.TransferDtos.TransferRequest;
import com.subharjun.paymentservice.web.dto.TransferDtos.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
@Validated
@Tag(name = "Transfers", description = "Move money between accounts")
public class TransferController {

    private final TransferService transferService;

    @PostMapping
    @Operation(summary = "Execute a transfer", description = """
                    Requires an Idempotency-Key header. Send the same key to safely retry a request
                    whose response you did not receive: the transfer executes at most once, and a
                    repeat call returns the original result rather than moving money twice.
                    """)
    public ResponseEntity<TransferResponse> transfer(
            @Parameter(description = "Unique per payment attempt", example = "pay-2026-08-05-a1b2c3")
                    @RequestHeader("Idempotency-Key")
                    @NotBlank
                    @Size(max = 64)
                    String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {

        Transfer transfer = transferService.transfer(idempotencyKey, request);
        return ResponseEntity.created(URI.create("/api/v1/transfers/" + transfer.getId()))
                .body(TransferResponse.from(transfer));
    }

    @GetMapping("/{transferId}")
    @Operation(summary = "Fetch a transfer by id")
    public TransferResponse getTransfer(@PathVariable UUID transferId) {
        return TransferResponse.from(transferService.getTransfer(transferId));
    }
}
