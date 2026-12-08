package com.flowforge.request.service;

import org.springframework.core.io.Resource;

import java.io.InputStream;

public interface FileStorageService {

    void store(String storageKey, InputStream inputStream);

    Resource loadAsResource(String storageKey);

    void delete(String storageKey);
}
