package app.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import app.organicmaps.sdk.routing.CarDirection;
import app.organicmaps.sdk.routing.PedestrianDirection;
import app.organicmaps.wear.protocol.WearTurn;
import org.junit.Test;

public class NavigationServiceWearTurnTest
{
  @Test
  public void pedestrianFarFromTurnGoesStraight()
  {
    assertEquals(WearTurn.STRAIGHT,
                 NavigationService.toWearTurn(CarDirection.NoTurn, PedestrianDirection.NoTurn, true));
  }

  @Test
  public void pedestrianUsesPedestrianDirection()
  {
    assertEquals(WearTurn.LEFT,
                 NavigationService.toWearTurn(CarDirection.TurnRight, PedestrianDirection.TurnLeft, true));
    assertEquals(WearTurn.DESTINATION,
                 NavigationService.toWearTurn(CarDirection.NoTurn, PedestrianDirection.ReachedYourDestination, true));
  }

  @Test
  public void vehicleUsesCarDirection()
  {
    assertEquals(WearTurn.SHARP_LEFT,
                 NavigationService.toWearTurn(CarDirection.TurnSharpLeft, PedestrianDirection.TurnRight, false));
    assertEquals(WearTurn.EXIT_HIGHWAY_RIGHT,
                 NavigationService.toWearTurn(CarDirection.ExitHighwayToRight, PedestrianDirection.NoTurn, false));
  }

  @Test
  public void vehicleWithoutTurnHasNoArrow()
  {
    assertNull(NavigationService.toWearTurn(CarDirection.NoTurn, PedestrianDirection.GoStraight, false));
  }

  @Test
  public void everyRoundaboutDirectionIsRoundabout()
  {
    for (final CarDirection direction :
         new CarDirection[] {CarDirection.EnterRoundAbout, CarDirection.StayOnRoundAbout, CarDirection.LeaveRoundAbout})
      assertEquals(WearTurn.ROUNDABOUT, NavigationService.toWearTurn(direction, PedestrianDirection.NoTurn, false));
  }
}
