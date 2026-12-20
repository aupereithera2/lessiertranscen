package net.minecraftforge.lessiertranscen;

import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.locks.LockSupport;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;
import org.slf4j.Logger;

/**
 * Independent shared-OpenGL-context 60 FPS background render thread for End Of Srp Lite.
 */
public final class SrpLiteAsyncSwordRendererClass
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TARGET_SIZE = 256;
    private static final long FRAME_INTERVAL_NANOS = 16_666_667L;
    private static final long START_NANOS = System.nanoTime();

    private static final String FULLSCREEN_VSH =
            "#version 150\n"
                    + "in vec2 Position;\n"
                    + "in vec2 UV0;\n"
                    + "out vec2 texCoord0;\n"
                    + "out vec4 vertexColor;\n"
                    + "void main() {\n"
                    + "    gl_Position = vec4(Position, 0.0, 1.0);\n"
                    + "    texCoord0 = UV0;\n"
                    + "    vertexColor = vec4(1.0);\n"
                    + "}\n";

    private static volatile boolean initialized;
    private static volatile boolean failed;
    private static volatile boolean running;
    private static volatile int readyTextureId;
    private static volatile long readyFence;

    private static long sharedWindow;
    private static String fragmentSource;
    private static byte[] maskPngBytes;
    private static byte[] voxelPngBytes;
    private static byte[] glintPngBytes;

    private SrpLiteAsyncSwordRendererClass()
    {}

    private static final void ensureStartedOnRenderThread()
    {
        if (initialized || failed)
        {
            return;
        }
        synchronized (SrpLiteAsyncSwordRendererClass.class)
        {
            if (initialized || failed)
            {
                return;
            }
            initialized = true;
            try
            {
                Minecraft mc = Minecraft.getInstance();
                if (mc == null)
                {
                    failed = true;
                    return;
                }
                Window win = mc.getWindow();
                if (win == null)
                {
                    failed = true;
                    return;
                }
                long mainHandle = win.getWindow();
                if (mainHandle == 0L)
                {
                    failed = true;
                    return;
                }

                fragmentSource = readResourceText("/assets/lessiertranscen/shaders/core/end_of_srparasites.fsh");
                maskPngBytes = readResourceBytes("/assets/lessiertranscen/textures/item/end_of_srparasites.png");
                voxelPngBytes = readResourceBytes("/assets/lessiertranscen/textures/item/srp_save_voxels.png");
                glintPngBytes = readResourceBytes("/assets/lessiertranscen/textures/item/bw_glint.png");
                if (fragmentSource == null || maskPngBytes == null || voxelPngBytes == null || glintPngBytes == null)
                {
                    failed = true;
                    return;
                }

                long prevCtx = GLFW.glfwGetCurrentContext();
                GLFW.glfwDefaultWindowHints();
                GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
                GLFW.glfwWindowHint(GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
                GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
                GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_API);
                GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
                GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 2);
                GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
                GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);

                long created = GLFW.glfwCreateWindow(1, 1, "", 0L, mainHandle);
                GLFW.glfwDefaultWindowHints();
                if (prevCtx != 0L)
                {
                    GLFW.glfwMakeContextCurrent(prevCtx);
                }
                if (created == 0L)
                {
                    LOGGER.warn("[end_of_srp_lite] Shared GLFW context unavailable; using direct shader fallback");
                    failed = true;
                    return;
                }

                sharedWindow = created;
                running = true;
                boot_AliceHotSpot.spawnNativeDaemon("SrParasitesLite-SwordGLThread", new Runnable()
                {
                    @Override
                    public final void run()
                    {
                        glWorkerLoop();
                    }
                }, Math.min(Thread.MAX_PRIORITY, Thread.NORM_PRIORITY + 1));
            } catch (Throwable err)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("SrpLiteAsyncSwordRendererClass.java:141", err); 
                LOGGER.warn("[end_of_srp_lite] Async GL renderer init failed; using fallback", err);
                failed = true;
            }
        }
    }

    static final int acquireReadyTexture()
    {
        if (failed)
        {
            return 0;
        }
        ensureStartedOnRenderThread();
        int tex = readyTextureId;
        if (tex != 0)
        {
            long fence = readyFence;
            if (fence != 0L && GL32.glIsSync(fence))
            {
                GL32.glWaitSync(fence, 0, GL32.GL_TIMEOUT_IGNORED);
            }
        }
        return tex;
    }

    private static final void glWorkerLoop()
    {
        int program = 0;
        int vao = 0;
        int vbo = 0;
        int maskTex = 0;
        int voxelTex = 0;
        int glintTex = 0;
        int[] fbos = new int[2];
        int[] colorTexs = new int[2];
        long[] fences = new long[2];

        try
        {
            GLFW.glfwMakeContextCurrent(sharedWindow);
            GL.createCapabilities();

            program = compileProgram(FULLSCREEN_VSH, fragmentSource);
            if (program == 0)
            {
                failed = true;
                return;
            }

            maskTex = uploadPngTexture(maskPngBytes, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE);
            voxelTex = uploadPngTexture(voxelPngBytes, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE);
            glintTex = uploadPngTexture(glintPngBytes, GL11.GL_LINEAR, GL11.GL_REPEAT);
            if (maskTex == 0 || voxelTex == 0 || glintTex == 0)
            {
                failed = true;
                return;
            }

            float[] quad = {
                    -1.0F, -1.0F, 0.0F, 1.0F,
                     1.0F, -1.0F, 1.0F, 1.0F,
                     1.0F,  1.0F, 1.0F, 0.0F,
                    -1.0F, -1.0F, 0.0F, 1.0F,
                     1.0F,  1.0F, 1.0F, 0.0F,
                    -1.0F,  1.0F, 0.0F, 0.0F
            };
            vao = GL30.glGenVertexArrays();
            vbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            FloatBuffer fb = BufferUtils.createFloatBuffer(quad.length);
            fb.put(quad).flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, fb, GL15.GL_STATIC_DRAW);
            int posLoc = GL20.glGetAttribLocation(program, "Position");
            int uvLoc = GL20.glGetAttribLocation(program, "UV0");
            if (posLoc >= 0)
            {
                GL20.glEnableVertexAttribArray(posLoc);
                GL20.glVertexAttribPointer(posLoc, 2, GL11.GL_FLOAT, false, 16, 0L);
            }
            if (uvLoc >= 0)
            {
                GL20.glEnableVertexAttribArray(uvLoc);
                GL20.glVertexAttribPointer(uvLoc, 2, GL11.GL_FLOAT, false, 16, 8L);
            }
            GL30.glBindVertexArray(0);

            for (int i = 0; i < 2; i++)
            {
                colorTexs[i] = GL11.glGenTextures();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, colorTexs[i]);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, TARGET_SIZE, TARGET_SIZE, 0,
                        GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

                fbos[i] = GL30.glGenFramebuffers();
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbos[i]);
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                        GL11.GL_TEXTURE_2D, colorTexs[i], 0);
                int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
                if (status != GL30.GL_FRAMEBUFFER_COMPLETE)
                {
                    failed = true;
                    return;
                }
            }
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);

            int uSampler0 = GL20.glGetUniformLocation(program, "Sampler0");
            int uSampler1 = GL20.glGetUniformLocation(program, "Sampler1");
            int uSampler2 = GL20.glGetUniformLocation(program, "Sampler2");
            int uTime = GL20.glGetUniformLocation(program, "Time");
            int uMillis = GL20.glGetUniformLocation(program, "TimeMillis");
            int uEdge = GL20.glGetUniformLocation(program, "EdgeFlag");

            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_BLEND);

            int writeIdx = 0;
            while (running)
            {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && !mc.isRunning())
                {
                    break;
                }
                long frameStart = System.nanoTime();

                if (fences[writeIdx] != 0L)
                {
                    GL32.glClientWaitSync(fences[writeIdx], 0, 5_000_000L);
                    GL32.glDeleteSync(fences[writeIdx]);
                    fences[writeIdx] = 0L;
                }

                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbos[writeIdx]);
                GL11.glViewport(0, 0, TARGET_SIZE, TARGET_SIZE);
                GL11.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

                GL20.glUseProgram(program);
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, maskTex);
                if (uSampler0 >= 0) GL20.glUniform1i(uSampler0, 0);

                GL13.glActiveTexture(GL13.GL_TEXTURE1);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, voxelTex);
                if (uSampler1 >= 0) GL20.glUniform1i(uSampler1, 1);

                GL13.glActiveTexture(GL13.GL_TEXTURE2);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, glintTex);
                if (uSampler2 >= 0) GL20.glUniform1i(uSampler2, 2);

                float seconds = (float) ((frameStart - START_NANOS) * 1.0e-9D);
                float millis = (float) (System.currentTimeMillis() % 14619000L);
                if (uTime >= 0) GL20.glUniform1f(uTime, seconds);
                if (uMillis >= 0) GL20.glUniform1f(uMillis, millis);
                if (uEdge >= 0) GL20.glUniform1f(uEdge, 0.0F);

                GL30.glBindVertexArray(vao);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
                GL30.glBindVertexArray(0);
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);

                long sync = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                GL11.glFlush();

                fences[writeIdx] = sync;
                readyFence = sync;
                readyTextureId = colorTexs[writeIdx];
                writeIdx ^= 1;

                long elapsed = System.nanoTime() - frameStart;
                long sleep = FRAME_INTERVAL_NANOS - elapsed;
                if (sleep > 500_000L)
                {
                    LockSupport.parkNanos(sleep);
                }
            }
        } catch (Throwable err)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("SrpLiteAsyncSwordRendererClass.java:326", err); 
            LOGGER.warn("[end_of_srp_lite] Async GL render thread exited; using direct fallback", err);
            readyTextureId = 0;
            failed = true;
        } finally
        {
            readyTextureId = 0;
            readyFence = 0L;
            try
            {
                for (int i = 0; i < 2; i++)
                {
                    if (fences[i] != 0L) GL32.glDeleteSync(fences[i]);
                    if (fbos[i] != 0) GL30.glDeleteFramebuffers(fbos[i]);
                    if (colorTexs[i] != 0) GL11.glDeleteTextures(colorTexs[i]);
                }
                if (maskTex != 0) GL11.glDeleteTextures(maskTex);
                if (voxelTex != 0) GL11.glDeleteTextures(voxelTex);
                if (glintTex != 0) GL11.glDeleteTextures(glintTex);
                if (vbo != 0) GL15.glDeleteBuffers(vbo);
                if (vao != 0) GL30.glDeleteVertexArrays(vao);
                if (program != 0) GL20.glDeleteProgram(program);
                GLFW.glfwMakeContextCurrent(0L);
            } catch (Throwable ignored)
            { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("SrpLiteAsyncSwordRendererClass.java:350", ignored); 
            }
        }
    }

    private static final int compileProgram(String vsh, String fsh)
    {
        int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        GL20.glShaderSource(vs, vsh);
        GL20.glCompileShader(vs);
        if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE)
        {
            LOGGER.error("[end_of_srp_lite] Async VSH compile error: {}", GL20.glGetShaderInfoLog(vs));
            GL20.glDeleteShader(vs);
            return 0;
        }
        int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(fs, fsh);
        GL20.glCompileShader(fs);
        if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE)
        {
            LOGGER.error("[end_of_srp_lite] Async FSH compile error: {}", GL20.glGetShaderInfoLog(fs));
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            return 0;
        }
        int prog = GL20.glCreateProgram();
        GL20.glAttachShader(prog, vs);
        GL20.glAttachShader(prog, fs);
        GL20.glLinkProgram(prog);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE)
        {
            LOGGER.error("[end_of_srp_lite] Async shader link error: {}", GL20.glGetProgramInfoLog(prog));
            GL20.glDeleteProgram(prog);
            return 0;
        }
        return prog;
    }

    private static final int uploadPngTexture(byte[] pngBytes, int filter, int wrap) throws Exception
    {
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
        if (img == null)
        {
            return 0;
        }
        int w = img.getWidth();
        int h = img.getHeight();
        int[] argb = new int[w * h];
        img.getRGB(0, 0, w, h, argb, 0, w);
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        for (int i = 0; i < argb.length; i++)
        {
            int p = argb[i];
            buf.put((byte) ((p >>> 16) & 0xFF));
            buf.put((byte) ((p >>> 8) & 0xFF));
            buf.put((byte) (p & 0xFF));
            buf.put((byte) ((p >>> 24) & 0xFF));
        }
        buf.flip();

        int tex = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        return tex;
    }

    private static final byte[] readResourceBytes(String path)
    {
        byte[] vaulted = boot_Boot2.readVaultEntryBytes(path);
        if (vaulted != null)
        {
            return vaulted;
        }
        try (InputStream in = SrpLiteAsyncSwordRendererClass.class.getResourceAsStream(path))
        {
            if (in == null)
            {
                return null;
            }
            return in.readAllBytes();
        } catch (Throwable ignored)
        { net.minecraftforge.lessiertranscen.boot_TranscenLog.swallowed("SrpLiteAsyncSwordRendererClass.java:440", ignored); 
            return null;
        }
    }

    private static final String readResourceText(String path)
    {
        byte[] bytes = readResourceBytes(path);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }
}
