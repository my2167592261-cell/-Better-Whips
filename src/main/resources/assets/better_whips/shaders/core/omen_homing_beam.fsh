#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
in vec2 beamUV;
in vec4 beamColor;
in float viewDistance;
out vec4 fragColor;

// RGB vertex flags select isolated passes: white = exact pixel-row core,
// G=0 = row-colored ribbon bloom, R=0 = original sprite-colored body bloom.
// Glow color comes from the original texture, never a replacement palette.
vec3 emissionAt(ivec2 p,ivec2 size){
    if(p.x<0||p.y<0||p.x>=size.x||p.y>=size.y)return vec3(0.0);
    vec4 pixel=texelFetch(Sampler0,p,0);
    return pixel.rgb*pixel.a;
}
vec3 smoothEmission(vec2 uv,ivec2 size){
    vec2 p=uv*vec2(size)-0.5;
    ivec2 base=ivec2(floor(p));
    vec2 f=fract(p);
    return mix(mix(emissionAt(base,size),emissionAt(base+ivec2(1,0),size),f.x),
               mix(emissionAt(base+ivec2(0,1),size),emissionAt(base+ivec2(1,1),size),f.x),f.y);
}
void main(){
    ivec2 size=textureSize(Sampler0,0);
    int row=min(40,size.y-1); // Original WebP row 46, cropped PNG row 40 (zero based).
    float fog=FogEnd>FogStart?1.0-smoothstep(FogStart,FogEnd,viewDistance):1.0;
    float visibility=beamColor.a*ColorModulator.a*fog;
    if(beamColor.r<0.5){
        // The body's glow quad is 3x wider but has the SAME 2-block length.
        // Bilinear sampling plus a small longitudinal blur preserves the
        // white front / green rear emission while softening its optical halo.
        float across=(beamUV.x-0.5)*3.0;
        float falloff=exp(-0.5*across*across/(0.40*0.40));
        vec3 light=vec3(0.0);
        // Nine bilinear rows prevent the tiny source image from becoming
        // separate bright bands along the halo when the sprite turns.
        for(int i=-4;i<=4;i++){
            float offset=float(i)*0.045;
            float weight=exp(-0.5*float(i*i)/3.24);
            light+=smoothEmission(vec2(0.5,beamUV.y+offset),size)*weight;
        }
        light*=falloff*(0.39/4.46);
        // The white forward half is a longitudinal transparency gradient.
        // Bloom follows the same envelope, so it cannot paint over the fade.
        light*=smoothstep(0.0,0.55,beamUV.y)*(1.0-smoothstep(0.96,1.0,beamUV.y));
        if(max(light.r,max(light.g,light.b))*visibility<0.001)discard;
        fragColor=vec4(light*ColorModulator.rgb,visibility);
    }else if(beamColor.g<0.5){
        float across=(beamUV.y-0.5)*3.0;
        float falloff=exp(-0.5*across*across/(0.40*0.40));
        vec3 light=smoothEmission(vec2(0.5,(float(row)+0.5)/float(size.y)),size)*falloff*0.325;
        // Last 1.5 blocks of the 5-block center-to-tail strip fade smoothly.
        float tail=smoothstep(0.0,0.30,clamp(beamUV.x,0.0,1.0));
        visibility*=tail*smoothstep(0.0,0.12,1.0-clamp(beamUV.x,0.0,1.0));
        if(max(light.r,max(light.g,light.b))*visibility<0.001)discard;
        fragColor=vec4(light*ColorModulator.rgb,visibility);
    }else{
        // Original row pixels are unchanged. Glow is a separate padded strip.
        int column=clamp(int(floor(beamUV.y*float(size.x))),0,size.x-1);
        vec4 pixel=texelFetch(Sampler0,ivec2(column,row),0);
        // Last 1.5 blocks of the 5-block center-to-tail strip fade smoothly.
        float tail=smoothstep(0.0,0.30,clamp(beamUV.x,0.0,1.0));
        float head=smoothstep(0.0,0.06,1.0-clamp(beamUV.x,0.0,1.0));
        float alpha=pixel.a*visibility*tail*head;
        if(alpha<0.002)discard;
        fragColor=vec4(pixel.rgb*beamColor.rgb*ColorModulator.rgb,alpha);
    }
}
