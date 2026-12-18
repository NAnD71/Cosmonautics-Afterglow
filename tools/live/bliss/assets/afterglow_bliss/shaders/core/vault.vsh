#version 150
in vec3 Position;
in vec2 UV0;
uniform mat4 View;
uniform mat4 Project;
out vec3 Ray;
out vec2 GlassUV;
void main(){
    GlassUV=UV0;
    gl_Position=UV0.x<0. ? vec4(Position.xy,1.,1.) : Project*vec4(Position,1.);
    // Use the same pixel ray on both sides of the window, including on the
    // rotating launch frame.
    Ray=(View*gl_Position.xyww).xyz;
    // Bliss jitters the translucent depth buffer for TAA. Testing an unjittered
    // pane against its own depth intermittently rejects entire grazing faces.
    // Keep XY, W and near clipping intact, but don't let that duplicate depth
    // win. Depth writes are off. vault.fsh still requires clear opaque depth.
    if(UV0.x>=0.)gl_Position.z=min(gl_Position.z,0.);
}
