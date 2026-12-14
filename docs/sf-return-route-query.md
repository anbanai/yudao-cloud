# 顺丰退货轨迹：接入与排查

## 开通与配置

- 主动查询：在创建退货单的顺丰生产应用开通 `EXP_RECE_SEARCH_ROUTES`。参考[顺丰路由查询接口](https://open.sf-express.com/Api/ApiDetails?interName=路由查询接口-EXP_RECE_SEARCH_ROUTES&level3=397)第 1、2.3、2.5 节。只传运单号需要实际付款月结卡与顾客编码绑定，空路由也可能是查询权限不足，不代表尚未揽件。
- 主动推送：同一应用配置路由推送、可访问的回调地址和 `SF_LOGISTICS_CALLBACK_TOKEN`，开通 `EXP_RECE_REGISTER_ROUTE`。参考[顺丰路由注册接口](https://open.sf-express.com/Api/ApiDetails?interName=路由注册接口-EXP_RECE_REGISTER_ROUTE&level3=395)。本项目按运单号注册（`type="2"`，`attributeNo` 是运单号），提供可用的寄收方电话后四位。注册与查询的类型编号含义不同。

## 如何补查存量退货单

1. 部署后端后，进入退货退款详情，点击「查询退货轨迹」。无需重新预约。系统用运单关联的顺丰账号、`trackingType=2` 和原下单 `provider_order_no` 查询，不能替换成商城订单号或售后号。
2. 订单号查无轨迹时，改用 `trackingType=1`、`waybill_no` 和 `checkPhoneNo`。尾号取自退货取件人电话，缺失时使用退货收件人电话。无可用电话时保留普通运单号查询。无原下单号的记录直接查运单。接口异常、报文无法识别或单号不一致不会触发第二次请求。
3. 对照顺丰官方节点检查轨迹、实际发生时间和状态。若售后仍为 20，收到有效揽收时应推进为 30，不自动确认收货或退款。预约时间不限制轨迹入库。
4. 若后台响应 `code=0` 且 `data=[]`，核对 `msg` 内的查询方式和原因码；若未提供原因码，核对顺丰侧调用记录中的 `routeResps[].reasonCode`、`reasonRemark`。不分享令牌、电话或完整报文。若主动查询成功但自动更新失败，单独检查新运单的注册结果、推送投递记录和回调应答。手动查询成功不代表订阅已经建立。
