package eu.isygoit.lfs.service;

import eu.isygoit.lfs.api.impl.LakeFSApiService;
import eu.isygoit.s3.api.IAIStorApiService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * The type Min io service.
 */
@Slf4j
@Profile("LakeFS")
@Service
public class LakeFSService extends LakeFSApiService {


    /**
     * Instantiates a new Lake fs api service.
     *
     * @param lakeFSClientMap the lake fs client map
     * @param aiStorApiService the AIStor API service
     */
    public LakeFSService(Map<String, RestTemplate> lakeFSClientMap, IAIStorApiService aiStorApiService) {
        super(lakeFSClientMap, aiStorApiService);
    }
}
