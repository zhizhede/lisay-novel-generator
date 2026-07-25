package com.zzdzz.common.util;

/**
 * RSA 密钥对生成器（独立运行）
 *
 * <p>运行方式：
 * <pre>
 *   # Maven 方式
 *   mvn exec:java -Dexec.mainClass="com.zzdzz.common.util.RsaKeyGenerator"
 *
 *   # 编译后方式
 *   mvn package
 *   java -cp target/lisay-govel-generator.jar org.springframework.boot.loader.launch.PropertiesLauncher \
 *        -Dloader.main=com.zzdzz.common.util.RsaKeyGenerator
 * </pre>
 *
 * <p>或者更简单：在 IDE 里直接运行本类的 main 方法。
 */
public class RsaKeyGenerator {

    public static void main(String[] args) throws Exception {
        String[] pair = RsaUtil.generateKeyPair();
        String privateKey = pair[0];
        String publicKey = pair[1];

        System.out.println("=".repeat(70));
        System.out.println("RSA 2048-bit 密钥对生成成功！复制下面内容到 application.yml：");
        System.out.println("=".repeat(70));
        System.out.println();
        System.out.println("password:");
        System.out.println("  encrypt:");
        System.out.println("    enabled: true");
        System.out.println("    private-key: |");
        for (String line : privateKey.split("\n")) {
            System.out.println("      " + line);
        }
        System.out.println("    public-key: |");
        for (String line : publicKey.split("\n")) {
            System.out.println("      " + line);
        }
        System.out.println();
        System.out.println("=".repeat(70));
        System.out.println("公钥（前端调用 GET /api/auth/public-key 时会返回这个）：");
        System.out.println("=".repeat(70));
        System.out.println(publicKey);
    }
}