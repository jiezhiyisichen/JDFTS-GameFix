JDFTS-gamefix 加载界面背景素材目录
======================================
把图片或视频放在这里，按文件名顺序轮播，切换时黑场过渡。

图片：.png .jpg .jpeg .bmp .gif（每张停留 imageSeconds 秒，默认 8）
视频：.mp4 / .m4v（H.264 编码，播放到结尾后切下一个）
空目录：使用默认的深色渐变背景。

相关配置在 config/jdfts_splash.properties：
  backgroundDir=jdfts_splash   素材目录（相对游戏根目录）
  imageSeconds=8               每张图片停留秒数
  fadeMs=600                   黑场过渡时长（毫秒，单向）
  videoFps=25                  视频取帧帧率上限
