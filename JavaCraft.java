import org.lwjgl.*;
import org.lwjgl.glfw.*;
import org.lwjgl.opengl.*;
import org.lwjgl.system.*;

import java.nio.*;
import java.util.*;
import java.util.concurrent.*;

import static org.lwjgl.glfw.Callbacks.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.system.MemoryStack.*;
import static org.lwjgl.system.MemoryUtil.*;

public class JavaCraft {
    // ========== VARIABILE FEREASTRĂ ȘI INPUT ==========
    private long window;
    private int width = 1024;
    private int height = 768;
    private float mouseSensitivity = 0.2f;
    private float fov = 70.0f;
    private int renderDistance = 6;
    
    // ========== CAMERA (prima persoană) ==========
    private float camX = 0, camY = 10, camZ = 0;
    private float pitch = 0, yaw = -90;
    private float lastMouseX, lastMouseY;
    private boolean firstMouse = true;
    
    // ========== MIȘCARE ==========
    private boolean forward = false, back = false, left = false, right = false;
    private boolean jump = false;
    private float velocityY = 0;
    private boolean onGround = true;
    
    // ========== LUME ȘI GENERARE ==========
    private Map<String, Chunk> chunks = new ConcurrentHashMap<>();
    private Random random = new Random();
    private float timeOfDay = 0.5f;
    private boolean isDay = true;
    
    // ========== INVENTAR ȘI BLOCURI ==========
    private int selectedBlock = 1;
    private Inventory inventory;
    
    private String[] blockNames = {"", "Pământ", "Piatră", "Lemn", "Iarbă", "Nisip"};
    private int[] blockColors = {
        0,           // gol
        0x8B4513,    // pământ maro
        0x808080,    // piatră gri
        0x8B5A2B,    // lemn maro deschis
        0x228B22,    // iarbă verde
        0xF4E4A0     // nisip galben
    };
    
    // ========== UI ȘI MENIURI ==========
    private enum GameState { MENU, PLAYING, SETTINGS, INVENTORY }
    private GameState state = GameState.MENU;
    private boolean showChat = false;
    private StringBuilder chatInput = new StringBuilder();
    private List<String> chatMessages = new ArrayList<>();
    private List<String> commandHistory = new ArrayList<>();
    private int commandIndex = 0;
    
    // ========== SHADERE ==========
    private int shaderProgram;
    private int projectionLoc, viewLoc, modelLoc, brightnessLoc;
    
    // ========== TEXTURI ==========
    private int textureAtlas;
    
    // ========== TIMP ==========
    private long lastFrame;
    private float deltaTime;
    
    // ========== CLASĂ PENTRU ITEME ==========
    class ItemStack {
        int type;
        int count;
        ItemStack(int type, int count) { this.type = type; this.count = count; }
    }
    
    // ========== CLASĂ PENTRU INVENTAR ==========
    class Inventory {
        ItemStack[] items = new ItemStack[36];
        Inventory() {
            for (int i = 0; i < 36; i++) items[i] = new ItemStack(0, 0);
            items[0] = new ItemStack(1, 64);  // pământ
            items[1] = new ItemStack(2, 64);  // piatră
            items[2] = new ItemStack(3, 64);  // lemn
            items[3] = new ItemStack(4, 64);  // iarbă
            items[4] = new ItemStack(5, 64);  // nisip
        }
        void addItem(ItemStack stack) {
            for (int i = 0; i < 36; i++) {
                if (items[i].type == stack.type && items[i].count + stack.count <= 64) {
                    items[i].count += stack.count;
                    return;
                }
            }
            for (int i = 0; i < 36; i++) {
                if (items[i].type == 0) {
                    items[i] = stack;
                    return;
                }
            }
        }
        boolean removeItem(int type, int count) {
            for (int i = 0; i < 36; i++) {
                if (items[i].type == type && items[i].count >= count) {
                    items[i].count -= count;
                    if (items[i].count == 0) items[i].type = 0;
                    return true;
                }
            }
            return false;
        }
    }
    
    // ========== CLASĂ PENTRU CHUNK (16x128x16 blocuri) ==========
    class Chunk {
        int cx, cz;
        int[][][] blocks = new int[16][128][16];
        boolean needsRebuild = true;
        int vao, vbo, ebo;
        int vertexCount;
        
        Chunk(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
            generateTerrain();
        }
        
        void generateTerrain() {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int worldX = cx * 16 + x;
                    int worldZ = cz * 16 + z;
                    
                    // Înălțime bazată pe zgomot Perlin simplificat
                    double height = Math.sin(worldX * 0.1) * Math.cos(worldZ * 0.1) * 3;
                    height += Math.sin(worldX * 0.3) * 0.5;
                    height += Math.cos(worldZ * 0.3) * 0.5;
                    int groundLevel = (int)(10 + height);
                    
                    for (int y = 0; y < 128; y++) {
                        if (y < groundLevel - 3) {
                            blocks[x][y][z] = 2; // piatră
                        } else if (y < groundLevel - 1) {
                            blocks[x][y][z] = 1; // pământ
                        } else if (y < groundLevel) {
                            blocks[x][y][z] = 4; // iarbă
                        } else if (y == groundLevel && random.nextDouble() < 0.1) {
                            blocks[x][y][z] = 3; // lemn (arbore)
                            if (y + 1 < 128) blocks[x][y + 1][z] = 3;
                            if (y + 2 < 128) blocks[x][y + 2][z] = 3;
                        } else {
                            blocks[x][y][z] = 0;
                        }
                    }
                }
            }
        }
        
        void rebuildMesh() {
            if (!needsRebuild) return;
            needsRebuild = false;
            
            List<Float> vertices = new ArrayList<>();
            List<Integer> indices = new ArrayList<>();
            
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 128; y++) {
                    for (int z = 0; z < 16; z++) {
                        int block = blocks[x][y][z];
                        if (block == 0) continue;
                        
                        int worldX = cx * 16 + x;
                        int worldY = y;
                        int worldZ = cz * 16 + z;
                        
                        float r = ((blockColors[block] >> 16) & 0xFF) / 255f;
                        float g = ((blockColors[block] >> 8) & 0xFF) / 255f;
                        float b = (blockColors[block] & 0xFF) / 255f;
                        
                        // Verifică fețele și adaugă doar pe cele vizibile
                        if (getBlockAt(worldX, worldY + 1, worldZ) == 0) {
                            addFace(vertices, indices, worldX, worldY + 1, worldZ, 0, 1, r, g, b); // sus
                        }
                        if (getBlockAt(worldX, worldY - 1, worldZ) == 0) {
                            addFace(vertices, indices, worldX, worldY, worldZ, 0, -1, r, g, b); // jos
                        }
                        if (getBlockAt(worldX + 1, worldY, worldZ) == 0) {
                            addFace(vertices, indices, worldX + 1, worldY, worldZ, 1, 0, r, g, b); // dreapta
                        }
                        if (getBlockAt(worldX - 1, worldY, worldZ) == 0) {
                            addFace(vertices, indices, worldX, worldY, worldZ, -1, 0, r, g, b); // stânga
                        }
                        if (getBlockAt(worldX, worldY, worldZ + 1) == 0) {
                            addFace(vertices, indices, worldX, worldY, worldZ + 1, 0, 0, r, g, b, 1); // față Z+
                        }
                        if (getBlockAt(worldX, worldY, worldZ - 1) == 0) {
                            addFace(vertices, indices, worldX, worldY, worldZ, 0, 0, r, g, b, -1); // spate Z-
                        }
                    }
                }
            }
            
            if (vertices.isEmpty()) {
                vertexCount = 0;
                return;
            }
            
            float[] vertexArray = new float[vertices.size()];
            for (int i = 0; i < vertices.size(); i++) vertexArray[i] = vertices.get(i);
            int[] indexArray = new int[indices.size()];
            for (int i = 0; i < indices.size(); i++) indexArray[i] = indices.get(i);
            
            if (vao != 0) glDeleteVertexArrays(vao);
            if (vbo != 0) glDeleteBuffers(vbo);
            if (ebo != 0) glDeleteBuffers(ebo);
            
            vao = glGenVertexArrays();
            vbo = glGenBuffers();
            ebo = glGenBuffers();
            
            glBindVertexArray(vao);
            
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, vertexArray, GL_STATIC_DRAW);
            
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, indexArray, GL_STATIC_DRAW);
            
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 6 * 4, 0);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(1, 3, GL_FLOAT, false, 6 * 4, 3 * 4);
            glEnableVertexAttribArray(1);
            
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBindVertexArray(0);
            
            vertexCount = indices.size();
        }
        
        void addFace(List<Float> vertices, List<Integer> indices, int x, int y, int z, int dirX, int dirY, float r, float g, float b) {
            addFace(vertices, indices, x, y, z, dirX, dirY, r, g, b, 0);
        }
        
        void addFace(List<Float> vertices, List<Integer> indices, int x, int y, int z, int dirX, int dirY, float r, float g, float b, int dirZ) {
            int startIdx = vertices.size() / 6;
            
            float fx = x, fy = y, fz = z;
            
            if (dirX != 0) { // față X
                vertices.addAll(Arrays.asList(fx, fy, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx, fy + 1, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx, fy + 1, fz + 1, r, g, b));
                vertices.addAll(Arrays.asList(fx, fy, fz + 1, r, g, b));
            } else if (dirY != 0) { // față Y
                vertices.addAll(Arrays.asList(fx, fy, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx + 1, fy, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx + 1, fy, fz + 1, r, g, b));
                vertices.addAll(Arrays.asList(fx, fy, fz + 1, r, g, b));
            } else { // față Z
                vertices.addAll(Arrays.asList(fx, fy, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx + 1, fy, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx + 1, fy + 1, fz, r, g, b));
                vertices.addAll(Arrays.asList(fx, fy + 1, fz, r, g, b));
            }
            
            indices.add(startIdx);
            indices.add(startIdx + 1);
            indices.add(startIdx + 2);
            indices.add(startIdx);
            indices.add(startIdx + 2);
            indices.add(startIdx + 3);
        }
        
        void render() {
            if (vertexCount == 0) return;
            glBindVertexArray(vao);
            glDrawElements(GL_TRIANGLES, vertexCount, GL_UNSIGNED_INT, 0);
        }
    }
    
    // ========== METODA MAIN ==========
    public static void main(String[] args) {
        new JavaCraft().run();
    }
    
    public void run() {
        init();
        loop();
        cleanup();
    }
    
    private void init() {
        GLFWErrorCallback.createPrint(System.err).set();
        
        if (!glfwInit()) {
            throw new IllegalStateException("Unable to initialize GLFW");
        }
        
        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);
        glfwWindowHint(GLFW_SAMPLES, 4);
        
        window = glfwCreateWindow(width, height, "JavaCraft - 3D Block Game", NULL, NULL);
        if (window == NULL) {
            throw new RuntimeException("Failed to create window");
        }
        
        setupCallbacks();
        
        try (MemoryStack stack = stackPush()) {
            IntBuffer pWidth = stack.mallocInt(1);
            IntBuffer pHeight = stack.mallocInt(1);
            glfwGetWindowSize(window, pWidth, pHeight);
            GLFWVidMode vidmode = glfwGetVideoMode(glfwGetPrimaryMonitor());
            glfwSetWindowPos(window, (vidmode.width() - pWidth.get(0)) / 2, (vidmode.height() - pHeight.get(0)) / 2);
        }
        
        glfwMakeContextCurrent(window);
        glfwSwapInterval(1);
        glfwShowWindow(window);
        
        GL.createCapabilities();
        
        initShaders();
        generateWorld();
        inventory = new Inventory();
        
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        glEnable(GL_MULTISAMPLE);
        
        addChatMessage("=== JavaCraft ===");
        addChatMessage("Comenzi: /help, /give, /tp, /time, /fly");
        addChatMessage("WASD = miscare, Mouse = privire");
        addChatMessage("Click stanga = sparge, Click dreapta = pune");
        addChatMessage("1-5 = selecteaza bloc, T = chat, E = inventar");
        addChatMessage("ESC = meniu");
    }
    
    private void setupCallbacks() {
        glfwSetKeyCallback(window, (window, key, scancode, action, mods) -> {
            if (action == GLFW_PRESS) {
                if (key == GLFW_KEY_ESCAPE) {
                    if (state == GameState.PLAYING) state = GameState.MENU;
                    else if (state == GameState.MENU) state = GameState.PLAYING;
                    else if (state == GameState.SETTINGS || state == GameState.INVENTORY) state = GameState.MENU;
                }
            }
            
            if (state == GameState.PLAYING) {
                if (action == GLFW_PRESS) {
                    if (key == GLFW_KEY_W) forward = true;
                    if (key == GLFW_KEY_S) back = true;
                    if (key == GLFW_KEY_A) left = true;
                    if (key == GLFW_KEY_D) right = true;
                    if (key == GLFW_KEY_SPACE) jump = true;
                    if (key == GLFW_KEY_T) { showChat = true; chatInput.setLength(0); }
                    if (key == GLFW_KEY_E) state = GameState.INVENTORY;
                    if (key == GLFW_KEY_ENTER && showChat) {
                        if (chatInput.length() > 0) handleCommand(chatInput.toString());
                        chatInput.setLength(0);
                        showChat = false;
                    }
                    if (key >= GLFW_KEY_1 && key <= GLFW_KEY_5) {
                        selectedBlock = key - GLFW_KEY_1 + 1;
                        addChatMessage("Bloc selectat: " + blockNames[selectedBlock]);
                    }
                }
                if (action == GLFW_RELEASE) {
                    if (key == GLFW_KEY_W) forward = false;
                    if (key == GLFW_KEY_S) back = false;
                    if (key == GLFW_KEY_A) left = false;
                    if (key == GLFW_KEY_D) right = false;
                    if (key == GLFW_KEY_SPACE) jump = false;
                }
            } else if (state == GameState.MENU) {
                if (key == GLFW_KEY_ENTER && action == GLFW_PRESS) {
                    state = GameState.PLAYING;
                    glfwSetInputMode(window, GLFW_CURSOR, GLFW_CURSOR_DISABLED);
                }
            } else if (state == GameState.INVENTORY) {
                if (key == GLFW_KEY_E && action == GLFW_PRESS) state = GameState.PLAYING;
            }
        });
        
        glfwSetMouseButtonCallback(window, (window, button, action, mods) -> {
            if (state == GameState.PLAYING && action == GLFW_PRESS) {
                if (button == GLFW_MOUSE_BUTTON_1) breakBlock();
                if (button == GLFW_MOUSE_BUTTON_2) placeBlock();
            }
        });
        
        glfwSetCursorPosCallback(window, (window, xpos, ypos) -> {
            if (state != GameState.PLAYING) return;
            if (firstMouse) {
                lastMouseX = (float)xpos;
                lastMouseY = (float)ypos;
                firstMouse = false;
            }
            float dx = (float)xpos - lastMouseX;
            float dy = (float)ypos - lastMouseY;
            lastMouseX = (float)xpos;
            lastMouseY = (float)ypos;
            yaw += dx * mouseSensitivity;
            pitch -= dy * mouseSensitivity;
            if (pitch > 89) pitch = 89;
            if (pitch < -89) pitch = -89;
        });
        
        glfwSetScrollCallback(window, (window, xoffset, yoffset) -> {
            if (state == GameState.PLAYING) {
                selectedBlock += (int)yoffset;
                if (selectedBlock < 1) selectedBlock = 5;
                if (selectedBlock > 5) selectedBlock = 1;
                addChatMessage("Bloc selectat: " + blockNames[selectedBlock]);
            }
        });
    }
    
    private void initShaders() {
        String vertexShaderSource = 
            "#version 330 core\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aColor;\n" +
            "uniform mat4 projection;\n" +
            "uniform mat4 view;\n" +
            "uniform mat4 model;\n" +
            "out vec3 Color;\n" +
            "void main() {\n" +
            "    gl_Position = projection * view * model * vec4(aPos, 1.0);\n" +
            "    Color = aColor;\n" +
            "}\n";
        
        String fragmentShaderSource = 
            "#version 330 core\n" +
            "in vec3 Color;\n" +
            "out vec4 FragColor;\n" +
            "uniform float brightness;\n" +
            "void main() {\n" +
            "    FragColor = vec4(Color * brightness, 1.0);\n" +
            "}\n";
        
        int vertexShader = glCreateShader(GL_VERTEX_SHADER);
        glShaderSource(vertexShader, vertexShaderSource);
        glCompileShader(vertexShader);
        checkShaderCompile(vertexShader);
        
        int fragmentShader = glCreateShader(GL_FRAGMENT_SHADER);
        glShaderSource(fragmentShader, fragmentShaderSource);
        glCompileShader(fragmentShader);
        checkShaderCompile(fragmentShader);
        
        shaderProgram = glCreateProgram();
        glAttachShader(shaderProgram, vertexShader);
        glAttachShader(shaderProgram, fragmentShader);
        glLinkProgram(shaderProgram);
        checkProgramLink(shaderProgram);
        
        glDeleteShader(vertexShader);
        glDeleteShader(fragmentShader);
        
        projectionLoc = glGetUniformLocation(shaderProgram, "projection");
        viewLoc = glGetUniformLocation(shaderProgram, "view");
        modelLoc = glGetUniformLocation(shaderProgram, "model");
        brightnessLoc = glGetUniformLocation(shaderProgram, "brightness");
    }
    
    private void checkShaderCompile(int shader) {
        IntBuffer success = BufferUtils.createIntBuffer(1);
        glGetShaderiv(shader, GL_COMPILE_STATUS, success);
        if (success.get(0) == GL_FALSE) {
            String log = glGetShaderInfoLog(shader);
            throw new RuntimeException("Shader compilation failed:\n" + log);
        }
    }
    
    private void checkProgramLink(int program) {
        IntBuffer success = BufferUtils.createIntBuffer(1);
        glGetProgramiv(program, GL_LINK_STATUS, success);
        if (success.get(0) == GL_FALSE) {
            String log = glGetProgramInfoLog(program);
            throw new RuntimeException("Program linking failed:\n" + log);
        }
    }
    
    private void generateWorld() {
        for (int x = -renderDistance; x <= renderDistance; x++) {
            for (int z = -renderDistance; z <= renderDistance; z++) {
                chunks.put(x + "," + z, new Chunk(x, z));
            }
        }
    }
    
    private void updateWorld() {
        int px = (int)Math.floor(camX) >> 4;
        int pz = (int)Math.floor(camZ) >> 4;
        
        for (int x = px - renderDistance; x <= px + renderDistance; x++) {
            for (int z = pz - renderDistance; z <= pz + renderDistance; z++) {
                String key = x + "," + z;
                if (!chunks.containsKey(key)) {
                    chunks.put(key, new Chunk(x, z));
                }
            }
        }
        
        chunks.entrySet().removeIf(entry -> {
            int x = Integer.parseInt(entry.getKey().split(",")[0]);
            int z = Integer.parseInt(entry.getKey().split(",")[1]);
            return Math.abs(x - px) > renderDistance + 1 || Math.abs(z - pz) > renderDistance + 1;
        });
        
        for (Chunk chunk : chunks.values()) {
            chunk.rebuildMesh();
        }
    }
    
    private void updateCamera() {
        float speed = 15.0f * deltaTime;
        float dx = 0, dz = 0;
        float radYaw = (float)Math.toRadians(yaw);
        
        if (forward) { dx += Math.sin(radYaw) * speed; dz += Math.cos(radYaw) * speed; }
        if (back) { dx -= Math.sin(radYaw) * speed; dz -= Math.cos(radYaw) * speed; }
        if (left) { dx -= Math.cos(radYaw) * speed; dz += Math.sin(radYaw) * speed; }
        if (right) { dx += Math.cos(radYaw) * speed; dz -= Math.sin(radYaw) * speed; }
        
        camX += dx;
        camZ += dz;
        
        if (jump && onGround) {
            velocityY = 6.0f;
            onGround = false;
        }
        
        if (!onGround) {
            velocityY -= 25.0f * deltaTime;
            camY += velocityY * deltaTime;
            
            int feetX = (int)Math.floor(camX);
            int feetZ = (int)Math.floor(camZ);
            int feetY = (int)Math.floor(camY - 0.5f);
            
            if (getBlockAt(feetX, feetY, feetZ) != 0) {
                camY = feetY + 1.5f;
                velocityY = 0;
                onGround = true;
            }
            
            if (camY < 0) {
                camY = 30;
                camX = 0;
                camZ = 0;
                velocityY = 0;
                onGround = true;
                addChatMessage("Ai cazut! Ai fost teleportat la spawn.");
            }
        } else {
            int feetX = (int)Math.floor(camX);
            int feetZ = (int)Math.floor(camZ);
            int feetY = (int)Math.floor(camY - 0.6f);
            onGround = getBlockAt(feetX, feetY, feetZ) != 0;
        }
        
        timeOfDay += 0.002f * deltaTime * 60;
        if (timeOfDay > 1) timeOfDay -= 1;
        isDay = timeOfDay > 0.2f && timeOfDay < 0.8f;
    }
    
    private int getBlockAt(int x, int y, int z) {
        if (y < 0 || y >= 128) return 0;
        String key = (x >> 4) + "," + (z >> 4);
        Chunk chunk = chunks.get(key);
        if (chunk == null) return 0;
        int lx = x & 15;
        int lz = z & 15;
        return chunk.blocks[lx][y][lz];
    }
    
    private void setBlockAt(int x, int y, int z, int block) {
        if (y < 0 || y >= 128) return;
        String key = (x >> 4) + "," + (z >> 4);
        Chunk chunk = chunks.get(key);
        if (chunk != null) {
            int lx = x & 15;
            int lz = z & 15;
            chunk.blocks[lx][y][lz] = block;
            chunk.needsRebuild = true;
            
            // Reconstruiește chunk-urile vecine dacă e la margine
            if (lx == 0) { Chunk neighbor = chunks.get((x>>4)-1 + "," + (z>>4)); if(neighbor != null) neighbor.needsRebuild = true; }
            if (lx == 15) { Chunk neighbor = chunks.get((x>>4)+1 + "," + (z>>4)); if(neighbor != null) neighbor.needsRebuild = true; }
            if (lz == 0) { Chunk neighbor = chunks.get((x>>4) + "," + ((z>>4)-1)); if(neighbor != null) neighbor.needsRebuild = true; }
            if (lz == 15) { Chunk neighbor = chunks.get((x>>4) + "," + ((z>>4)+1)); if(neighbor != null) neighbor.needsRebuild = true; }
        }
    }
    
    private void breakBlock() {
        for (float dist = 0; dist < 6; dist += 0.1f) {
            float radYaw = (float)Math.toRadians(yaw);
            float radPitch = (float)Math.toRadians(pitch);
            float x = camX + (float)(Math.sin(radYaw) * Math.cos(radPitch)) * dist;
            float y = camY + (float)(Math.sin(radPitch)) * dist;
            float z = camZ + (float)(Math.cos(radYaw) * Math.cos(radPitch)) * dist;
            int bx = (int)Math.floor(x), by = (int)Math.floor(y), bz = (int)Math.floor(z);
            int block = getBlockAt(bx, by, bz);
            if (block != 0) {
                setBlockAt(bx, by, bz, 0);
                inventory.addItem(new ItemStack(block, 1));
                addChatMessage("Ai spart " + blockNames[block]);
                break;
            }
        }
    }
    
    private void placeBlock() {
        if (!inventory.removeItem(selectedBlock, 1)) {
            addChatMessage("Nu ai destule " + blockNames[selectedBlock] + "!");
            return;
        }
        
        for (float dist = 0; dist < 5; dist += 0.1f) {
            float radYaw = (float)Math.toRadians(yaw);
            float radPitch = (float)Math.toRadians(pitch);
            float x = camX + (float)(Math.sin(radYaw) * Math.cos(radPitch)) * dist;
            float y = camY + (float)(Math.sin(radPitch)) * dist;
            float z = camZ + (float)(Math.cos(radYaw) * Math.cos(radPitch)) * dist;
            int bx = (int)Math.floor(x), by = (int)Math.floor(y), bz = (int)Math.floor(z);
            
            if (getBlockAt(bx, by, bz) != 0) {
                // Mergem înapoi cu un pas
                float prevX = camX + (float)(Math.sin(radYaw) * Math.cos(radPitch)) * (dist - 0.15f);
                float prevY = camY + (float)(Math.sin(radPitch)) * (dist - 0.15f);
                float prevZ = camZ + (float)(Math.cos(radYaw) * Math.cos(radPitch)) * (dist - 0.15f);
                int pbx = (int)Math.floor(prevX), pby = (int)Math.floor(prevY), pbz = (int)Math.floor(prevZ);
                
                if (getBlockAt(pbx, pby, pbz) == 0) {
                    setBlockAt(pbx, pby, pbz, selectedBlock);
                    addChatMessage("Ai plasat " + blockNames[selectedBlock]);
                }
                break;
            }
        }
    }
    
    private void handleCommand(String input) {
        if (input.startsWith("/")) {
            String[] parts = input.substring(1).split(" ");
            String cmd = parts[0].toLowerCase();
            
            switch (cmd) {
                case "help":
                    addChatMessage("Comenzi: /help, /give <bloc> [cantitate], /tp <x> <y> <z>, /time [day/night], /fly, /pos");
                    break;
                case "give":
                    if (parts.length >= 2) {
                        try {
                            int blockType = Integer.parseInt(parts[1]);
                            int amount = parts.length >= 3 ? Integer.parseInt(parts[2]) : 1;
                            if (blockType >= 1 && blockType <= 5) {
                                inventory.addItem(new ItemStack(blockType, amount));
                                addChatMessage("Ai primit " + amount + "x " + blockNames[blockType]);
                            }
                        } catch (NumberFormatException e) {
                            addChatMessage("Folosire: /give <1-5> [cantitate]");
                        }
                    }
                    break;
                case "tp":
                    if (parts.length >= 4) {
                        try {
                            camX = Float.parseFloat(parts[1]);
                            camY = Float.parseFloat(parts[2]);
                            camZ = Float.parseFloat(parts[3]);
                            addChatMessage("Teleportat la " + camX + " " + camY + " " + camZ);
                        } catch (NumberFormatException e) {
                            addChatMessage("Folosire: /tp <x> <y> <z>");
                        }
                    }
                    break;
                case "time":
                    if (parts.length >= 2) {
                        if (parts[1].equals("day")) timeOfDay = 0.6f;
                        else if (parts[1].equals("night")) timeOfDay = 0.1f;
                        addChatMessage("Timp setat la " + parts[1]);
                    }
                    break;
                case "pos":
                    addChatMessage("Poziție: " + (int)camX + ", " + (int)camY + ", " + (int)camZ);
                    break;
                default:
                    addChatMessage("Comandă necunoscută: " + cmd);
            }
        }
    }
    
    private void addChatMessage(String msg) {
        chatMessages.add(msg);
        if (chatMessages.size() > 10) chatMessages.remove(0);
        System.out.println("[CHAT] " + msg);
    }
    
    private void render() {
        glClearColor(0.5f, 0.7f, 1.0f, 1.0f);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        
        // Matricea de proiecție
        float aspect = (float)width / height;
        float radFov = (float)Math.toRadians(fov);
        float tanHalfFov = (float)Math.tan(radFov / 2);
        float zNear = 0.1f, zFar = 1000f;
        
        float[] projection = new float[16];
        projection[0] = 1f / (aspect * tanHalfFov);
        projection[5] = 1f / tanHalfFov;
        projection[10] = -(zFar + zNear) / (zFar - zNear);
        projection[11] = -1;
        projection[14] = -(2 * zFar * zNear) / (zFar - zNear);
        
        // Matricea de view
        float radYaw = (float)Math.toRadians(yaw);
        float radPitch = (float)Math.toRadians(pitch);
        float cosYaw = (float)Math.cos(radYaw);
        float sinYaw = (float)Math.sin(radYaw);
        float cosPitch = (float)Math.cos(radPitch);
        float sinPitch = (float)Math.sin(radPitch);
        
        float[] view = new float[16];
        view[0] = cosYaw;
        view[1] = sinPitch * sinYaw;
        view[2] = -cosPitch * sinYaw;
        view[4] = 0;
        view[5] = cosPitch;
        view[6] = sinPitch;
        view[8] = sinYaw;
        view[9] = -sinPitch * cosYaw;
        view[10] = cosPitch * cosYaw;
        
        float tx = -camX;
        float ty = -camY;
        float tz = -camZ;
        view[12] = tx * view[0] + ty * view[4] + tz * view[8];
        view[13] = tx * view[1] + ty * view[5] + tz * view[9];
        view[14] = tx * view[2] + ty * view[6] + tz * view[10];
        view[15] = 1;
        
        glUseProgram(shaderProgram);
        glUniformMatrix4fv(projectionLoc, false, projection);
        glUniformMatrix4fv(viewLoc, false, view);
        
        float brightness = isDay ? (0.7f + timeOfDay * 0.6f) : (0.2f + timeOfDay * 0.5f);
        glUniform1f(brightnessLoc, brightness);
        
        float[] model = new float[16];
        model[0] = model[5] = model[10] = model[15] = 1;
        glUniformMatrix4fv(modelLoc, false, model);
        
        for (Chunk chunk : chunks.values()) {
            chunk.render();
        }
        
        if (state == GameState.MENU) renderMenu();
        if (state == GameState.INVENTORY) renderInventory();
        if (showChat) renderChat();
        renderCrosshair();
        renderHotbar();
        
        glfwSwapBuffers(window);
    }
    
    private void renderMenu() {
        glDisable(GL_DEPTH_TEST);
        glMatrixMode(GL_PROJECTION);
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1, 1);
        glMatrixMode(GL_MODELVIEW);
        glLoadIdentity();
        
        glBegin(GL_QUADS);
        glColor4f(0, 0, 0, 0.7f);
        glVertex2f(0, 0);
        glVertex2f(width, 0);
        glVertex2f(width, height);
        glVertex2f(0, height);
        glEnd();
        
        glEnable(GL_DEPTH_TEST);
    }
    
    private void renderInventory() {
        glDisable(GL_DEPTH_TEST);
        glMatrixMode(GL_PROJECTION);
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1, 1);
        glMatrixMode(GL_MODELVIEW);
        glLoadIdentity();
        
        int invWidth = 450;
        int invHeight = 300;
        int invX = (width - invWidth) / 2;
        int invY = (height - invHeight) / 2;
        
        glBegin(GL_QUADS);
        glColor4f(0.2f, 0.2f, 0.2f, 0.95f);
        glVertex2f(invX, invY);
        glVertex2f(invX + invWidth, invY);
        glVertex2f(invX + invWidth, invY + invHeight);
        glVertex2f(invX, invY + invHeight);
        glEnd();
        
        for (int i = 0; i < 36; i++) {
            int slotX = invX + 20 + (i % 9) * 45;
            int slotY = invY + 50 + (i / 9) * 45;
            
            glBegin(GL_LINE_LOOP);
            glColor3f(1, 1, 1);
            glVertex2f(slotX, slotY);
            glVertex2f(slotX + 35, slotY);
            glVertex2f(slotX + 35, slotY + 35);
            glVertex2f(slotX, slotY + 35);
            glEnd();
            
            if (inventory.items[i].type != 0) {
                glColor3f(1, 1, 1);
                // Desenăm un pătrat colorat pentru bloc
                glBegin(GL_QUADS);
                int col = blockColors[inventory.items[i].type];
                float r = ((col >> 16) & 0xFF) / 255f;
                float g = ((col >> 8) & 0xFF) / 255f;
                float b = (col & 0xFF) / 255f;
                glColor3f(r, g, b);
                glVertex2f(slotX + 3, slotY + 3);
                glVertex2f(slotX + 32, slotY + 3);
                glVertex2f(slotX + 32, slotY + 32);
                glVertex2f(slotX + 3, slotY + 32);
                glEnd();
                
                if (inventory.items[i].count > 1) {
                    String countStr = String.valueOf(inventory.items[i].count);
                    // Notă: text rendering ar necesita o bibliotecă, omitem aici
                }
            }
        }
        
        glEnable(GL_DEPTH_TEST);
    }
    
    private void renderChat() {
        glDisable(GL_DEPTH_TEST);
        glMatrixMode(GL_PROJECTION);
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1, 1);
        glMatrixMode(GL_MODELVIEW);
        glLoadIdentity();
        
        glBegin(GL_QUADS);
        glColor4f(0, 0, 0, 0.6f);
        glVertex2f(10, height - 200);
        glVertex2f(400, height - 200);
        glVertex2f(400, height);
        glVertex2f(10, height);
        glEnd();
        
        for (int i = 0; i < chatMessages.size(); i++) {
            // Omitem textul propriu-zis din cauza lipsei unei biblioteci de font
        }
        
        glBegin(GL_LINE_LOOP);
        glColor3f(1, 1, 1);
        glVertex2f(10, height - 30);
        glVertex2f(width - 10, height - 30);
        glVertex2f(width - 10, height - 5);
        glVertex2f(10, height - 5);
        glEnd();
        
        glEnable(GL_DEPTH_TEST);
    }
    
    private void renderCrosshair() {
        glDisable(GL_DEPTH_TEST);
        glMatrixMode(GL_PROJECTION);
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1, 1);
        glMatrixMode(GL_MODELVIEW);
        glLoadIdentity();
        
        int cx = width / 2;
        int cy = height / 2;
        
        glBegin(GL_LINES);
        glColor3f(1, 1, 1);
        glVertex2f(cx - 10, cy);
        glVertex2f(cx - 3, cy);
        glVertex2f(cx + 3, cy);
        glVertex2f(cx + 10, cy);
        glVertex2f(cx, cy - 10);
        glVertex2f(cx, cy - 3);
        glVertex2f(cx, cy + 3);
        glVertex2f(cx, cy + 10);
        glEnd();
        
        glEnable(GL_DEPTH_TEST);
    }
    
    private void renderHotbar() {
        glDisable(GL_DEPTH_TEST);
        glMatrixMode(GL_PROJECTION);
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1, 1);
        glMatrixMode(GL_MODELVIEW);
        glLoadIdentity();
        
        int slotWidth = 50;
        int startX = (width - slotWidth * 5) / 2;
        int y = height - 60;
        
        for (int i = 0; i < 5; i++) {
            int slotX = startX + i * slotWidth;
            
            if (i + 1 == selectedBlock) {
                glBegin(GL_QUADS);
                glColor4f(1, 1, 1, 0.5f);
                glVertex2f(slotX, y);
                glVertex2f(slotX + slotWidth, y);
                glVertex2f(slotX + slotWidth, y + slotWidth);
                glVertex2f(slotX, y + slotWidth);
                glEnd();
            }
            
            glBegin(GL_LINE_LOOP);
            glColor3f(1, 1, 1);
            glVertex2f(slotX, y);
            glVertex2f(slotX + slotWidth, y);
            glVertex2f(slotX + slotWidth, y + slotWidth);
            glVertex2f(slotX, y + slotWidth);
            glEnd();
            
            glBegin(GL_QUADS);
            int col = blockColors[i + 1];
            float r = ((col >> 16) & 0xFF) / 255f;
            float g = ((col >> 8) & 0xFF) / 255f;
            float b = (col & 0xFF) / 255f;
            glColor3f(r, g, b);
            glVertex2f(slotX + 5, y + 5);
            glVertex2f(slotX + slotWidth - 5, y + 5);
            glVertex2f(slotX + slotWidth - 5, y + slotWidth - 5);
            glVertex2f(slotX + 5, y + slotWidth - 5);
            glEnd();
        }
        
        glEnable(GL_DEPTH_TEST);
    }
    
    private void loop() {
        lastFrame = System.nanoTime();
        
        while (!glfwWindowShouldClose(window)) {
            long now = System.nanoTime();
            deltaTime = (now - lastFrame) / 1_000_000_000.0f;
            if (deltaTime > 0.1f) deltaTime = 0.1f;
            lastFrame = now;
            
            if (state == GameState.PLAYING) {
                updateWorld();
                updateCamera();
            }
            
            render();
            
            glfwPollEvents();
        }
    }
    
    private void cleanup() {
        for (Chunk chunk : chunks.values()) {
            if (chunk.vao != 0) glDeleteVertexArrays(chunk.vao);
            if (chunk.vbo != 0) glDeleteBuffers(chunk.vbo);
            if (chunk.ebo != 0) glDeleteBuffers(chunk.ebo);
        }
        if (shaderProgram != 0) glDeleteProgram(shaderProgram);
        if (textureAtlas != 0) glDeleteTextures(textureAtlas);
        
        glfwFreeCallbacks(window);
        glfwDestroyWindow(window);
        glfwTerminate();
        glfwSetErrorCallback(null).free();
    }
}
