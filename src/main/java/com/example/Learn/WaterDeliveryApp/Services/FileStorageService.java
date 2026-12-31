package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Stores supplier images after checking the real file type (magic bytes), not the file name. */
@Service
public class FileStorageService {

    private static final long MAX_BYTES = 2L * 1024 * 1024;

    private final Path root;

    public FileStorageService(AppProperties props) {
        this.root = Path.of(props.uploadsDir()).toAbsolutePath().normalize();
    }

    public String storeImage(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        if (file.getSize() > MAX_BYTES) throw new BusinessException("Image is too large. Maximum size is 2 MB.");
        byte[] head = new byte[12];
        try (InputStream in = file.getInputStream()) {
            int read = in.readNBytes(head, 0, head.length);
            String ext = detect(head, read);
            if (ext == null) throw new BusinessException("Please upload a JPG, PNG or WebP image.");
            Files.createDirectories(root);
            Path target = root.resolve(UUID.randomUUID() + "." + ext).normalize();
            if (!target.startsWith(root)) throw new BusinessException("Invalid file name.");
            file.transferTo(target);
            return "/uploads/" + target.getFileName();
        } catch (IOException e) {
            throw new BusinessException("We could not save the image. Please try again.");
        }
    }

    static String detect(byte[] h, int len) {
        if (len >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "jpg";
        if (len >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        if (len >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "webp";
        return null;
    }
}
