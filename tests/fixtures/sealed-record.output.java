public sealed interface Shape permits Circle, Rectangle{
  record Circle(double radius)implements Shape{}
  record Rectangle(double width, double height)implements Shape{}
}
