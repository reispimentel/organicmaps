@testable import Organic_Maps__Debug_
import UIKit
import XCTest

final class RecentlyDeletedCategoriesViewControllerTests: XCTestCase {
  @MainActor
  private func showLists() throws -> (MockRecentlyDeletedCategoriesManager, RecentlyDeletedCategoriesViewController) {
    let manager = MockRecentlyDeletedCategoriesManager()
    manager.categories = ["Cafe", "Park"].map {
      RecentlyDeletedCategory(title: $0, fileURL: URL(fileURLWithPath: $0), deletionDate: Date())
    }
    let model = RecentlyDeletedCategoriesViewModel(bookmarksManager: manager)
    let controller = RecentlyDeletedCategoriesViewController(viewModel: model)
    let scene = try XCTUnwrap(MapsAppDelegate.theApp().window?.windowScene)
    let window = UIWindow(windowScene: scene)
    window.rootViewController = controller
    window.isHidden = false
    addTeardownBlock { window.isHidden = true }
    controller.view.layoutIfNeeded()
    return (manager, controller)
  }

  @MainActor
  private func tap(_ title: String, in toolbar: UIToolbar) throws {
    let button = try XCTUnwrap(toolbar.items?.first { $0.title == title })
    let action = try XCTUnwrap(button.action)
    XCTAssertTrue(UIApplication.shared.sendAction(action, to: button.target, from: button, for: nil))
  }

  @MainActor
  func testSecondDeleteTapPresentsConfirmationWithoutDeletingRemainingLists() throws {
    let (manager, controller) = try showLists()
    let toolbar = controller.toolBar
    let first = IndexPath(row: 0, section: 0)
    controller.tableView.selectRow(at: first, animated: false, scrollPosition: .none)
    controller.tableView(controller.tableView, didSelectRowAt: first)
    try tap(L("delete"), in: toolbar)
    XCTAssertNil(controller.presentedViewController)
    XCTAssertEqual(manager.deletedURLs.map(\.lastPathComponent), ["Cafe"])

    try tap(L("delete_all"), in: toolbar)
    let alert = try XCTUnwrap(controller.presentedViewController as? UIAlertController)
    XCTAssertEqual(alert.preferredStyle, .alert)
    XCTAssertEqual(alert.title, L("bookmarks_delete_all_confirmation"))
    XCTAssertEqual(alert.actions.first { $0.style == .cancel }?.title, L("cancel"))
    XCTAssertEqual(alert.actions.first { $0.style == .destructive }?.title, L("delete_all"))
    XCTAssertEqual(manager.categories.map(\.title), ["Park"])
  }

  @MainActor
  func testToolbarTracksVisibleListsAndSelection() throws {
    let (manager, controller) = try showLists()
    let search = try XCTUnwrap(controller.navigationItem.searchController?.searchBar)
    let toolbar = controller.toolBar
    controller.searchBarTextDidBeginEditing(search)
    controller.searchBar(search, textDidChange: "Cafe")
    controller.searchBarTextDidEndEditing(search)
    XCTAssertTrue(toolbar.isHidden)

    controller.searchBarTextDidBeginEditing(search)
    controller.searchBar(search, textDidChange: "a")
    XCTAssertTrue(toolbar.isHidden)
    controller.searchBarTextDidEndEditing(search)
    XCTAssertFalse(toolbar.isHidden)
    XCTAssertEqual(toolbar.items?.compactMap(\.title), [L("recover_all"), L("delete_all")])

    let table = controller.tableView
    let first = IndexPath(row: 0, section: 0)
    table.selectRow(at: first, animated: false, scrollPosition: .none)
    controller.tableView(table, didSelectRowAt: first)
    let clear = try XCTUnwrap(controller.navigationItem.rightBarButtonItem)
    let action = try XCTUnwrap(clear.action)
    XCTAssertTrue(UIApplication.shared.sendAction(action, to: clear.target, from: clear, for: nil))
    XCTAssertNil(table.indexPathsForSelectedRows)
    XCTAssertTrue(manager.deletedURLs.isEmpty)
    XCTAssertTrue(manager.recoveredURLs.isEmpty)

    controller.searchBar(search, textDidChange: "Park")
    table.selectRow(at: first, animated: false, scrollPosition: .none)
    controller.tableView(table, didSelectRowAt: first)
    XCTAssertEqual(toolbar.items?.compactMap(\.title), [L("recover"), L("delete")])
    try tap(L("recover"), in: toolbar)
    XCTAssertEqual(manager.recoveredURLs.map(\.lastPathComponent), ["Park"])
    XCTAssertTrue(toolbar.isHidden)
  }

  @MainActor
  func testIncomingListResetsSearchAndSelection() throws {
    let (manager, controller) = try showLists()
    let search = try XCTUnwrap(controller.navigationItem.searchController?.searchBar)
    search.text = "Park"
    controller.searchBar(search, textDidChange: "Park")
    let table = controller.tableView
    let first = IndexPath(row: 0, section: 0)
    table.selectRow(at: first, animated: false, scrollPosition: .none)
    controller.tableView(table, didSelectRowAt: first)
    XCTAssertEqual(table.numberOfRows(inSection: 0), 1)

    let recover = try XCTUnwrap(controller.toolBar.items?.first { $0.title == L("recover") })
    let delete = try XCTUnwrap(controller.toolBar.items?.first { $0.title == L("delete") })
    manager.observer?.onBookmarksLoadFinished?()
    XCTAssertEqual(search.text, "Park")
    XCTAssertEqual(table.indexPathsForSelectedRows, [first])

    let incoming = RecentlyDeletedCategory(title: "Zoo", fileURL: URL(fileURLWithPath: "Zoo"), deletionDate: Date())
    manager.categories.insert(incoming, at: 0)
    manager.observer?.onBookmarksCategoryDeleted?(1)

    XCTAssertEqual(table.numberOfRows(inSection: 0), 3)
    XCTAssertNil(table.indexPathsForSelectedRows)
    XCTAssertNil(controller.navigationItem.rightBarButtonItem)
    XCTAssertTrue((search.text ?? "").isEmpty)
    XCTAssertTrue(search.isUserInteractionEnabled)
    XCTAssertFalse(controller.toolBar.isHidden)
    XCTAssertEqual(controller.toolBar.items?.compactMap(\.title), [L("recover_all"), L("delete_all")])
    for item in [recover, delete] {
      let action = try XCTUnwrap(item.action)
      UIApplication.shared.sendAction(action, to: item.target, from: item, for: nil)
    }
    XCTAssertNil(controller.presentedViewController)
    XCTAssertTrue(manager.deletedURLs.isEmpty)
    XCTAssertTrue(manager.recoveredURLs.isEmpty)
  }
}
