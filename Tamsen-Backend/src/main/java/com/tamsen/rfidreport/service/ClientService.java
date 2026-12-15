package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.ClientRegisterRequest;
import com.tamsen.rfidreport.dto.ClientRegisterResponse;
import com.tamsen.rfidreport.model.Client;
import com.tamsen.rfidreport.repository.ClientRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class ClientService {

    private final ClientRepository clientRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public ClientService(ClientRepository clientRepository) {
        this.clientRepository = clientRepository;
    }

    public ClientRegisterResponse registerClient(ClientRegisterRequest request) {


        String clientId = request.getClientId();

        String rawSecret = generateClientSecret();

        String hashedSecret = passwordEncoder.encode(rawSecret);

        // 🔹 Save to DB
        Client client = new Client();
        client.setClientId(clientId);
        client.setSecretHash(hashedSecret);
        client.setClientName(request.getClientName());
        client.setScopes(request.getScopes());
        client.setStatus("ACTIVE");
        client.setRateLimit(request.getRateLimit());

        clientRepository.save(client);

        return new ClientRegisterResponse(
                clientId,
                rawSecret,
                "Client registered successfully. Save the secret securely."
        );
    }


    private String generateClientId(String name) {
        return name.toLowerCase().replaceAll("\\s+", "") + "_" + System.currentTimeMillis();
    }


    private String generateClientSecret() {
        return UUID.randomUUID().toString() + UUID.randomUUID().toString();
    }
}