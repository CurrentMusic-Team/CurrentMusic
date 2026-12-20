// 首页风格切换工具
// 在浏览器控制台运行以下命令切换首页风格：

// 切换到 CurrentMusicX 简洁版首页：
// localStorage.setItem('cm-home-style', 'cmx-simple'); location.reload();

// 切换回标准版首页：
// localStorage.removeItem('cm-home-style'); location.reload();

console.log('CurrentMusic 首页风格工具已加载');
console.log('当前首页风格:', localStorage.getItem('cm-home-style') || '标准版');
console.log('');
console.log('切换命令：');
console.log('简洁版: localStorage.setItem("cm-home-style", "cmx-simple"); location.reload();');
console.log('标准版: localStorage.removeItem("cm-home-style"); location.reload();');
