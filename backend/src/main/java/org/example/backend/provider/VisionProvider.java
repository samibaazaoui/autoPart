package org.example.backend.provider;

import org.example.backend.dto.ProviderResultDTO;

import java.util.List;

public interface VisionProvider {

    String getProviderName();

    ProviderResultDTO analyze(List<byte[]> images);
}