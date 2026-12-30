package eu.isygoit.factory;

import eu.isygoit.enums.IEnumStorage;
import eu.isygoit.service.IObjectStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.BeanFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StorageFactoryServiceTest {

    @Mock
    private BeanFactory beanFactory;

    @InjectMocks
    private StorageFactoryService storageFactoryService;

    @Mock
    private IObjectStorageService aiStorService;

    @Mock
    private IObjectStorageService garageService;

    @Test
    void testGetService_AiStor() {
        // Arrange
        String beanName = "AIStorStorageService";
        when(beanFactory.getBean(beanName, IObjectStorageService.class)).thenReturn(aiStorService);

        // Act
        IObjectStorageService result = storageFactoryService.getService(IEnumStorage.Types.AISTOR);

        // Assert
        assertNotNull(result);
        assertEquals(aiStorService, result);
        verify(beanFactory, times(1)).getBean(beanName, IObjectStorageService.class);
    }

    @Test
    void testGetService_Garage() {
        // Arrange
        String beanName = "GarageStorageService";
        when(beanFactory.getBean(beanName, IObjectStorageService.class)).thenReturn(garageService);

        // Act
        IObjectStorageService result = storageFactoryService.getService(IEnumStorage.Types.GARAGE);

        // Assert
        assertNotNull(result);
        assertEquals(garageService, result);
        verify(beanFactory, times(1)).getBean(beanName, IObjectStorageService.class);
    }
}
