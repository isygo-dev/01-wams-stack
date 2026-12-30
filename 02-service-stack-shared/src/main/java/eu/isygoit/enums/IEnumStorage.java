package eu.isygoit.enums;

/**
 * The interface Enum storage.
 */
public interface IEnumStorage {

    /**
     * The constant STR_ENUM_SIZE.
     */
    int STR_ENUM_SIZE = 32;

    /**
     * The enum Types.
     */
    enum Types implements IEnum {
        /**
         * AIStor storage types.
         */
        AISTOR("AiStor"),
        /**
         * Garage storage types.
         */
        GARAGE("Garage"),
        /**
         * SeaweedFS storage types.
         */
        SEAWEEDFS("SeaweedFS"),
        /**
         * Ceph storage types.
         */
        CEPH("Ceph"),
        /**
         * Google Cloud Storage types.
         */
        GCS("GCS"),
        /**
         * Amazon S3 storage types.
         */
        AMAZON_S3("AmazonS3"),
        /**
         * IBM Cloud Object Storage types.
         */
        IBM_COS("IBMCOS"),
        /**
         * Azure Blob Storage types.
         */
        AZURE_BLOB("AzureBlob"),
        /**
         * Azure Stack Hub Blob Storage types.
         */
        AZURE_STACK("AzureStack");

        private final String meaning;

        Types(String meaning) {
            this.meaning = meaning;
        }

        public String meaning() {
            return meaning;
        }
    }
}
