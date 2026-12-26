# FPVvanilla - First Person View Animation Framework for Minecraft

A Minecraft Paper 26.3 plugin that provides a first-person view animation system using Core Shaders and custom weapon models.

## Features

- **Custom Weapon Models**: Import Blockbench models as first-person weapons
- **Shader-Based Animation**: Uses GLSL shaders for smooth animations
- **Multiple Animation Support**: Supports up to 96 custom animations across 32 banks
- **Dynamic Camera Tracking**: Adjusts for player stance (standing, crouching, swimming)
- **Blockbench Integration**: Includes Blockbench plugin for model export
- **Vertex Texture Compilation**: Efficient vertex data storage in texture atlases

## Requirements

- **Minecraft**: 26.3 (Java 25)
- **Server**: Paper 26.3 or compatible
- **Java**: 25

## Project Structure

```
FPVvanilla/
├── src/main/java/com/fpv/          # Plugin source code
│   ├── animation/                  # Animation engine
│   ├── api/                        # Public API
│   ├── command/                    # Command handlers
│   ├── pack/                       # Model compilation
│   ├── rig/                        # Player rig management
│   └── FPVPlugin.java             # Main plugin class
├── src/main/resources/             # Configuration and resources
│   ├── shaders/                    # Core shaders
│   ├── config.yml                  # Plugin configuration
│   └── paper-plugin.yml           # Plugin metadata
├── resourcepack/                   # Client resource pack
│   └── assets/minecraft/shaders/  # Client shaders
├── blockbench/                     # Blockbench plugin
│   └── fpv_vanilla.js             # Blockbench export plugin
├── src/test/java/                  # Unit tests
├── tests/                         # Integration tests
├── build.gradle.kts               # Build configuration
└── settings.gradle.kts            # Gradle settings
```

## Installation

### Building the Plugin

1. Clone the repository:
   ```bash
   git clone https://github.com/yourusername/FPVvanilla.git
   cd FPVvanilla
   ```

2. Build the plugin:
   ```bash
   ./gradlew build
   ```

3. The plugin JAR will be available at `build/libs/FPVvanilla-1.0.0-SNAPSHOT.jar`

### Installing Blockbench Plugin

1. Open Blockbench
2. Go to File → Plugins
3. Click "Open Plugin Folder"
4. Copy `blockbench/fpv_vanilla.js` to the plugins folder
5. Restart Blockbench

## Usage

### Creating Models

1. Create a weapon model in Blockbench
2. Use the FPV rig template (available in the FPV menu)
3. Animate your model
4. Export using the FPV export option

### Using the Plugin

1. Place the plugin JAR in your server's `plugins` folder
2. Place the generated resource pack in your server's resource pack folder
3. Use commands:
   - `/fpv display <model>`: Display a custom weapon model
   - `/fpv reload`: Reload models and animations
   - `/fpv help`: Show available commands

## Configuration

Edit `config.yml` to configure:
- Model compilation settings
- Resource pack output location
- Animation limits

## Development

### Running Tests

```bash
./gradlew test
```

### Code Style

The project follows standard Java conventions. Key classes include:

- `FPVPlugin`: Main plugin entry point
- `FPVRigManager`: Manages player rig instances
- `FpvMcCompiler`: Compiles Blockbench models to FPV format
- `AnimationEngine`: Handles animation playback

## Known Limitations

- Maximum 96 custom animations total
- Single texture per model
- Fixed 1.2 second maximum animation length
- No off-hand support (intentionally removed)

## License

MIT License - see LICENSE file for details

## Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Add tests for new functionality
5. Submit a pull request