package pe.edu.utp.icastay.gallery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration
class PhotoStorageConfiguration {
    @Bean
    @ConditionalOnProperty(name = "icastay.photos.provider", havingValue = "local", matchIfMissing = true)
    LocalPhotoStorage localPhotoStorage(@Value("${icastay.photos.root}") String root) {
        return new LocalPhotoStorage(root);
    }

    @Bean
    @ConditionalOnProperty(name = "icastay.photos.provider", havingValue = "supabase")
    SupabasePhotoStorage supabasePhotoStorage(
            @Value("${icastay.photos.supabase-url:}") String url,
            @Value("${icastay.photos.supabase-service-role-key:}") String key) {
        return new SupabasePhotoStorage(url, key);
    }
}
