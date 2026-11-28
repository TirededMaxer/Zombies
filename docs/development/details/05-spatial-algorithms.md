# 地图几何与安全位置算法

## 几何输入

`spatial-adopted`定义游戏边界x[-48,58]、y[65,89]、z[-31,76]，8区域4147个地板代理单元、8门、30窗。完整原块ID/data、NBT见规范源，[逐坐标导出](../contracts/spatial-blocks.json)列出全部门和窗板状态，提供施工时可直接使用的坐标清单。

floor_cells的Y只是离线代理值，尤其半砖不能直接当玩家脚Y。适配层在该XZ向候选Y附近扫描实际碰撞盒最高支撑面，取站得下的surfaceY，再按surfaceY至surfaceY+2.9判区域；同XZ多个楼层选择与玩家脚高度匹配者。两个候选同距时先精确本格，再3D距离，再regionId，不能以文件出现顺序抖动归属。

## 安全脚点

SafePositionQuery输入worldRef、preferredFeet、allowedRegions、entityWidth/height、avoidPlayersRadius可0。玩家采用实际standing AABB（不要用潜行高度在起身时卡顶）；怪物用真实实体尺寸。脚下向下0.05探测至少一个支撑碰撞面，身体盒与固体没有正体积重叠；边界接触允许。安全点在bounds且区域已开，禁止水/岩浆/火/虚空作为返还点。

区域、地图边界和避让检查由SafePositionQuery负责；碰撞、支撑、危险方块及相邻区块加载统一调用StandingSpace.safe。沿用1e-7格接触容差，兼容原生float身体宽度与客户端double接触坐标。玩家复活、怪物落点/脱困和原状返还使用同一几何规则。

确定性搜索先原点；再水平方块中心在半径1、2、3的Chebyshev壳层，按与原点平方距、Y差绝对值、X、Z排序，每点检查原Y上下2格的实际支撑面，Y先最近后较高。全部失败返回NO_SAFE_POSITION，不自行扩大到未开区域。Boss另加与全部ALIVE脚距>=3；尸体救援默认原anchor若新实心块侵入才走此搜索。

机器复活多个玩家共享买家原安全点，彼此不阻挡；玩家出生四点按固定roster席位，掉线后再加入仍占原席位。outside recovery优先lastSafe，失效再初始席位；全部无解进入技术暂停/中止而非传到世界spawn随机地方。

## 门和窗锚点

门触发center为closed_blocks坐标的min/max体积中心（每max加1后求平均），校验3格球；文字仍用holograms独立anchor。门查询选与输入命中方块有关的doorId；双侧操作目标是尚未开的邻接区域。目标与买家所属侧不邻接则NOT_ACCESSIBLE。

窗口板列表按y,x,z排序，同序用于拆除/修复；当前第一缺失板为修复目标，第一存在板为拆除目标。breakAnchor在材料未直接给字段时采用板体积中心，repairAnchor采用insideLanding脚点；break眼距平方严格<9，repair玩家脚距<=2。输入层按insideLanding距离排序，并直接调用WindowService的统一资格判断；不能用高处breakAnchor再筛选玩家脚坐标。受敌阻挡检查针对正在修的那块板中心到敌人实际AABB的最近点，平方距<=4即阻挡，不用敌人脚点忽略其身体已贴近窗板的情况。

vault轨迹P(t)=lerp(spawn,insideLanding,u)+(0,4*0.35*u*(1-u),0)，u=i/12，i=1..12，进入VAULT的当帧更新i=1。禁用普通导航运动但保留可受伤；末端再次查AABB，失败保持VAULT_PENDING并重选该窗安全落点，每20tick重试，纳入卡怪/无窗口监控，不能永久关闭碰撞。

## 主怪出生与退让

主怪token保存difficulty、round、wave、mobId、visualId、plannedAt、retryCount，另保存首次预留的logicalMobId与首次非空合法候选抽取的preferredWindowId。候选按窗口ID排序，要求外侧实际身体和同区inside landing均安全；零候选不抽数。每次调用只返回当前合法列表中首个ID不小于原首选的窗，无项则回环到首项，只尝试一次注册；失败原token/逻辑ID/首选留队，不重抽、不在同帧突破生成预算。精确提交与异常责任见[出生合同](23-rejection-placement.md)。

出生时先创建未注册实体、清原AI/掉落、赋model/HP/attributes并定位，全部成功后才把token从pending转active；任何异常移除临时实体，计retry，不给显示计数假扣1。主怪限额预留在创建前，释放名额在成功注册或回滚后完成。

子怪黄金角theta=i*pi*(3-sqrt(5))，初始候选父脚+(0.5*cos(theta),0,0.5*sin(theta))，其中i从0；队列冻结parentAnchor，允许区由该父anchor确定，不由偏移点或重试时父体位置确定。不合法走同3格安全搜索但限制父anchor已开区。没有安全点排队最多20tick，保留预留名额；处理结束再进行本tick清场检查。

## 世界事件拦截

自有实例禁止玩家Break/Place、桶、火焰蔓延、燃烧毁块、流体扩散、爆炸毁块、实体搬方块、活塞改变关卡、随机自然刷怪和任意实体掉物。自有服务改门/窗使用WorldMutationContext令牌，监听器区分本插件白名单更新，不错误取消自身改图。普通服务器世界不受这些拦截影响。

天气/时间固定；禁自然再生和mob spawning；不能关闭所有entity ticking，因为玩家动画、导航和实体追踪仍需要。维持需要的1.8碰撞与光照，预加载完成后允许引擎重算光照，但禁止生成新chunk。

## 检测与清理

每场ResourceRegistry持world路径manifest、chunk锁集合、server实体集合、packet展示集合、临时viewer块集合。世界卸载前所有online玩家离开，offline restore位置也不得指向将删除实例；解除chunk锁后卸载不保存比赛破坏，删除受控目录。

删除路径必须为world container的直接受控后代且manifest.matchId完全匹配；目录内symlink不跟随。删除失败标ORPHAN_PENDING_DELETE，重启只删除该manifest对象，不按名字前缀粗暴删除其他世界。模板SHA在clone前后校验；加载失败保留错误副本用于诊断，默认最多最近3份，其余管理员可明确清理。
