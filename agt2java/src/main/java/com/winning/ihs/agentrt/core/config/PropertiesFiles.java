package com.winning.ihs.agentrt.core.config;

import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** {@code .properties} 文件 UTF-8 加载（Java {@link Properties#load(InputStream)} 默认 ISO-8859-1） */
public final class PropertiesFiles {

    private PropertiesFiles() {
    }

    public static Properties loadUtf8(Resource resource) throws IOException {
        Properties props = new Properties();
        try (InputStream in = resource.getInputStream()) {
            loadUtf8(props, in);
        }
        return props;
    }

    public static void loadUtf8(Properties props, InputStream in) throws IOException {
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
    }
}
