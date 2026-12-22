package org.example.backend.controller;

import lombok.RequiredArgsConstructor;
import org.example.backend.dto.TecDocResultDTO;
import org.example.backend.dto.TecDocSearchRequest;
import org.example.backend.provider.TecDocAdapter;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tecdoc")
@RequiredArgsConstructor
public class TecDocController {

    private final TecDocAdapter tecDocAdapter;

    @PostMapping("/search")
    public TecDocResultDTO search(@RequestBody TecDocSearchRequest request) {
        return tecDocAdapter.search(request);
    }
}