// Opt-in only: copy into a NEW local test world's kubejs/server_scripts. Never ship in a modpack.
// Uses Fabric API's FakePlayer and QShop's actual server trade path; does not test client UI.
var testStarted = false, testPlayer = null, testBefore = 0, testAfter = 0, testWalletChanges = 0
QShopEvents.beforeTrade(e => {
  if (String(e.shop.id) !== 'qshop_kjs_qa') return
  testBefore++
  if (testBefore === 1) e.cancel()
})
QShopEvents.afterTrade(e => {
  if (String(e.shop.id) !== 'qshop_kjs_qa') return
  if (e.getPaidAmount('coins') !== 5) throw Error('incorrect settlement payload')
  testAfter++
})
QShopEvents.currencyChanged(e => {
  if (testPlayer && e.player.equals(testPlayer) && String(e.currency) === 'coins') testWalletChanges++
})
function checkFixture(result, label) { if (!result) throw Error('QShop Fabric KubeJS FAIL: ' + label) }
ServerEvents.tick(ev => {
  if (testStarted) return
  testStarted = true
  var id = 'qshop_kjs_qa'
  checkFixture(!QShop.exists(id), 'use a fresh world')
  checkFixture(QShop.createShop(id, 'QA', 'coins'), 'create')
  checkFixture(QShop.entry(id, 0).buy('minecraft:apple').price(5, 'coins').playerLimit(3).add(), 'entry builder')
  checkFixture(QShop.tab(id).name('Extra').add(), 'tab builder')
  checkFixture(QShop.getEffectivePrice(id,0,0,null) === 5, 'price')
  testPlayer = Java.loadClass('net.fabricmc.fabric.api.entity.FakePlayer').get(ev.server.overworld())
  var trade = Java.loadClass('com.qshop.trade.TradeService')
  QShop.setCurrency(testPlayer, 'coins', 20)
  trade.trade(testPlayer, id, 0, 0, 1)
  checkFixture(testBefore === 1 && testAfter === 0 && QShop.getBalance(testPlayer,'coins') === 20, 'cancel')
  trade.trade(testPlayer, id, 0, 0, 1)
  checkFixture(testBefore === 2 && testAfter === 1 && QShop.getBalance(testPlayer,'coins') === 15, 'commit')
  checkFixture(testWalletChanges === 2 && QShop.clearEntryLimits(id, 0, 0), 'wallet/limits')
  console.info('QShop Fabric KubeJS fixture PASS')
})
