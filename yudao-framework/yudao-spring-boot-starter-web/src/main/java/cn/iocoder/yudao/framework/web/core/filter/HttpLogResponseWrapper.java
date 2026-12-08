package cn.iocoder.yudao.framework.web.core.filter;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import java.io.ByteArrayOutputStream;
import java.io.FilterWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.Charset;

/** 写入原响应时保留有限的日志副本。由原容器负责字符编码、缓冲及提交。 */
final class HttpLogResponseWrapper extends HttpServletResponseWrapper {

    private final int limit;
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final StringBuilder chars = new StringBuilder();
    private ServletOutputStream stream;
    private PrintWriter writer;
    private boolean truncated;

    HttpLogResponseWrapper(HttpServletResponse response, int limit) {
        super(response);
        this.limit = limit;
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
        if (stream == null) {
            ServletOutputStream delegate = super.getOutputStream();
            stream = new ServletOutputStream() {
                @Override
                public void write(int value) throws IOException {
                    delegate.write(value);
                    if (bytes.size() < limit) {
                        bytes.write(value);
                    } else {
                        truncated = true;
                    }
                }

                @Override
                public void write(byte[] data, int off, int len) throws IOException {
                    delegate.write(data, off, len);
                    int count = Math.min(len, limit - bytes.size());
                    bytes.write(data, off, count);
                    truncated |= count < len;
                }

                @Override
                public boolean isReady() {
                    return delegate.isReady();
                }

                @Override
                public void setWriteListener(WriteListener listener) {
                    delegate.setWriteListener(listener);
                }

                @Override
                public void flush() throws IOException {
                    delegate.flush();
                }

                @Override
                public void close() throws IOException {
                    delegate.close();
                }
            };
        }
        return stream;
    }

    @Override
    public PrintWriter getWriter() throws IOException {
        if (writer == null) {
            writer = new PrintWriter(new FilterWriter(super.getWriter()) {
                @Override
                public void write(int value) throws IOException {
                    super.write(value);
                    if (chars.length() < limit) {
                        chars.append((char) value);
                    } else {
                        truncated = true;
                    }
                }

                @Override
                public void write(char[] data, int off, int len) throws IOException {
                    super.write(data, off, len);
                    int count = Math.min(len, limit - chars.length());
                    chars.append(data, off, count);
                    truncated |= count < len;
                }

                @Override
                public void write(String data, int off, int len) throws IOException {
                    super.write(data, off, len);
                    int count = Math.min(len, limit - chars.length());
                    chars.append(data, off, off + count);
                    truncated |= count < len;
                }
            });
        }
        return writer;
    }

    byte[] bodyBytes() {
        return writer == null ? bytes.toByteArray() : chars.toString().getBytes(Charset.forName(getCharacterEncoding()));
    }

    boolean isTruncated() {
        return truncated;
    }

    @Override
    public void resetBuffer() {
        super.resetBuffer();
        clearCapture();
    }

    @Override
    public void reset() {
        super.reset();
        clearCapture();
        stream = null;
        writer = null;
    }

    @Override
    public void sendError(int status, String message) throws IOException {
        super.sendError(status, message);
        clearCapture();
    }

    @Override
    public void sendError(int status) throws IOException {
        super.sendError(status);
        clearCapture();
    }

    @Override
    public void sendRedirect(String location) throws IOException {
        super.sendRedirect(location);
        clearCapture();
    }

    private void clearCapture() {
        bytes.reset();
        chars.setLength(0);
        truncated = false;
    }
}
