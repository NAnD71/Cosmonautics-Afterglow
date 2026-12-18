#version 150
in vec3 Position;
uniform mat4 ProjMat;
uniform mat4 ModelViewMat;
uniform mat4 View;
uniform int Mode;
out vec3 Ray;
void main(){
    Ray=Position;
    gl_Position = Mode == 2 ? vec4(Position,1.) : ProjMat * ModelViewMat * View * vec4(Position,1.);
}
