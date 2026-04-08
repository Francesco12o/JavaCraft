# JavaCraft

JavaCraft is a lightweight Java sandbox game inspired by block-building mechanics. Explore, build, and interact in a voxel-based world.

## Features

- Movement & Controls:
  - WASD to move
  - Mouse to look around
  - Left-click to break blocks
  - Right-click to place blocks
  - 1-5 to select items
  - T to chat
  - E to inventory
  - ESC to menu

- Gameplay Mechanics:
  - Block breaking and placing
  - Inventory system
  - Chat commands: /help, /give, /tp, /time, /fly

- Cross-Platform:
  - Linux ARM64 support
  - LWJGL 3.3.3 rendering

## Installation

Clone the repository:

git clone git@github.com:Francesco12o/JavaCraft.git  
cd JavaCraft

Run the game:

java -Djava.library.path=lib -cp ".:JavaCraft.jar:lib/*" JavaCraft

Optional (software rendering):

export LIBGL_ALWAYS_SOFTWARE=1  
export MESA_GL_VERSION_OVERRIDE=3.3  

## Build from Source

Compile:

javac JavaCraft.java

Run:

java -Djava.library.path=lib -cp ".:JavaCraft.jar:lib/*" JavaCraft

## License

MIT License

Copyright (c) 2026 Francesco12o

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.

IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
