package cn.iocoder.yudao.module.trade.enums.logistics;

public final class SfProductCodes {

    public static final String ECOMMERCE_STANDARD = "247";
    public static final String EXPRESS = "1";
    public static final String STANDARD = "2";

    public static final String RETURN_PRODUCT_PATTERN = STANDARD + "|" + ECOMMERCE_STANDARD;
    public static final String SHIPPING_PRODUCT_PATTERN = ECOMMERCE_STANDARD + "|" + STANDARD + "|" + EXPRESS;

    public static boolean isShippingProduct(String serviceCode) {
        return ECOMMERCE_STANDARD.equals(serviceCode) || EXPRESS.equals(serviceCode) || STANDARD.equals(serviceCode);
    }

    public static boolean isReturnProduct(String serviceCode) {
        return STANDARD.equals(serviceCode) || ECOMMERCE_STANDARD.equals(serviceCode);
    }

    private SfProductCodes() {
    }
}
